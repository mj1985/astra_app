package com.astraconnect.app.data

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

/** Rückmeldung zu einem gesendeten Fernbefehl. */
data class CommandUpdate(
    val correlationId: String,
    val code: String,
    val label: String,
    val final: Boolean,
    val success: Boolean,
)

/** Dienst und Parameter eines Fernbefehls – gemeinsam für App und Widget. */
data class RemoteCommand(val service: String, val params: JSONObject) {
    companion object {
        fun lock() = RemoteCommand("/Doors", JSONObject().put("action", "lock"))
        fun unlock() = RemoteCommand("/Doors", JSONObject().put("action", "unlock"))
        fun horn() = RemoteCommand("/Horn", JSONObject().put("nb_horn", "2").put("action", "activate"))
        fun lights() = RemoteCommand("/Lights", JSONObject().put("duration", "10").put("action", "activate"))

        /**
         * Laden sofort starten bzw. pausieren. Pausieren = verzögertes Laden ab der im Auto programmierten
         * Startzeit ([nextDelayedTime], sonst 22:00).
         */
        fun charging(start: Boolean, nextDelayedTime: String?): RemoteCommand {
            val (h, m) = RemoteControl.ptTime(nextDelayedTime) ?: (22 to 0)
            return charge(if (start) "immediate" else "delayed", h, m)
        }

        /** Verzögertes Laden mit neuer Startzeit – ändert die im Auto programmierte Startzeit. */
        fun delayedChargeAt(hour: Int, minute: Int) = charge("delayed", hour, minute)

        private fun charge(type: String, hour: Int, minute: Int) = RemoteCommand(
            "/VehCharge",
            JSONObject()
                .put("program", JSONObject().put("hour", hour).put("minute", minute))
                .put("type", type),
        )

        /** Auto wecken, damit es einen frischen Status an Opel meldet. */
        fun wakeUp() = RemoteCommand("/VehCharge/state", JSONObject().put("action", "state"))

        /** [status] = zuletzt abgerufener Status, damit gespeicherte Programme erhalten bleiben. */
        fun preconditioning(on: Boolean, status: JSONObject?) = RemoteCommand(
            "/ThermalPrecond",
            JSONObject()
                .put("asap", if (on) "activate" else "deactivate")
                .put("programs", RemoteControl.preconditioningPrograms(status)),
        )
    }
}

/**
 * Fernsteuerung über den MQTT-Dienst von Stellantis (wie die MyOpel-App).
 *
 *  - Einrichtung: SMS-Code anfordern → mit SMS-Code + MyOpel-PIN den OTP-Generator aktivieren.
 *  - Befehle: MQTT-Token holen (per Refresh-Token, sonst per neuem OTP-Code), per TLS mit
 *    mwa.mpsa.com:8885 verbinden, Befehl veröffentlichen, Antworten über das Antwort-Topic empfangen.
 */
class RemoteControl(
    private val store: SecureStore,
    private val auth: AuthRepository,
    private val http: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Prozessweit eine Sperre: App und Widget-Job dürfen nicht gleichzeitig einen OTP-Code verbrauchen.
    private val tokenMutex get() = TOKEN_MUTEX
    private val mqttMutex = Mutex()
    private val _updates = MutableSharedFlow<CommandUpdate>(extraBufferCapacity = 64)
    val updates = _updates.asSharedFlow()

    private var client: MqttClient? = null
    private var connectedToken: String? = null
    private var idleJob: Job? = null
    private val pending = ConcurrentHashMap<String, Pending>()
    /** Kennung dieser Instanz im Log – App und Widget-Job haben je eine eigene Verbindung. */
    private val logId = "rc" + Integer.toHexString(System.identityHashCode(this))

    private data class Pending(val vin: String, val service: String, val params: JSONObject, var retried: Boolean = false)

    val isActivated: Boolean get() = store.get(K_OTP) != null && store.get(K_CUSTOMER) != null

    // ------------------------------------------------------------------ Einrichtung

    /** Ermittelt die Kunden-ID und lässt Stellantis eine SMS mit Aktivierungscode schicken. */
    suspend fun requestSms() = withContext(Dispatchers.IO) {
        val assoc = call(apiUrl("/applications/cvs/v4/mauv/car-associations"), extra = mapOf("x-transaction-id" to "1234"))
        val arr = runCatching { JSONArray(assoc) }.getOrNull()
        val customer = arr?.optJSONObject(0)?.optString("customer").orEmpty()
        if (customer.isBlank()) throw ApiException("Kunden-ID konnte nicht ermittelt werden.")
        store.put(K_CUSTOMER, customer)
        call(apiUrl("/applications/cvs/v4/mobile/smsCode"), post = "")
        Unit
    }

    /** Aktiviert den OTP-Generator und holt testweise das erste MQTT-Token. */
    suspend fun activate(smsCode: String, pin: String) = withContext(Dispatchers.IO) {
        val otp = Otp.newSession()
        otp.activate(http, smsCode, pin)
        if (otp.missingSecret()) throw ApiException("Aktivierung unvollständig (kein Sicherheitsschlüssel vom OTP-Server). Bitte neue SMS anfordern.")
        store.put(K_OTP, otp.toJson())
        store.remove(K_MQTT_ACCESS, K_MQTT_REFRESH, K_MQTT_EXPIRES, K_MQTT_REFRESH_EXPIRES)
        try {
            mqttToken(force = true)
        } catch (e: ApiException) {
            // Halb eingerichteten Zustand nicht stehen lassen, sonst gilt die Fernsteuerung als aktiv.
            store.remove(K_OTP, K_MQTT_ACCESS, K_MQTT_REFRESH, K_MQTT_EXPIRES, K_MQTT_REFRESH_EXPIRES)
            if (e.httpCode == 400 && e.oauthError == "invalid_grant") throw ApiException(
                "Opel hat den Einmal-Code abgelehnt (invalid_grant). Häufigste Ursache: falsche PIN – gemeint ist " +
                    "die 4-stellige PIN, die du in der MyOpel-App für Fernbefehle festgelegt hast (nicht das Passwort). " +
                    "Außerdem erlaubt Opel nur wenige Codes pro Tag; nach mehreren Versuchen bis morgen warten.",
                400, "invalid_grant",
            )
            throw e
        }
        Unit
    }

    fun reset() {
        disconnect()
        store.remove(K_OTP, K_CUSTOMER, K_MQTT_ACCESS, K_MQTT_REFRESH, K_MQTT_EXPIRES, K_MQTT_REFRESH_EXPIRES)
    }

    // ------------------------------------------------------------------ Befehle

    /**
     * Sendet einen Befehl und liefert die Korrelations-ID. Ergebnisse kommen über [updates] – das hebt nichts auf:
     * Wer auf die Antwort wartet, muss vor dem Senden zuhören ([sendAndAwait]) bzw. die [id] vorher mit
     * [newCommandId] erzeugen und sich merken.
     */
    suspend fun send(vin: String, service: String, params: JSONObject, id: String = newCommandId()): String {
        pending[id] = Pending(vin, service, params)
        publish(id, forceToken = false)
        return id
    }

    /**
     * Sendet einen Befehl und wartet bis zu [timeoutMs] auf die endgültige Rückmeldung (null = keine gekommen).
     * Hört schon vor dem Senden zu – eine schnelle Antwort ginge sonst verloren. Liefert Korrelations-ID und Ergebnis.
     */
    suspend fun sendAndAwait(vin: String, service: String, params: JSONObject, timeoutMs: Long): Pair<String, CommandUpdate?> {
        val id = newCommandId()
        return id to awaitFinal(updates, id, timeoutMs) { send(vin, service, params, id) }
    }

    private suspend fun publish(correlationId: String, forceToken: Boolean) = withContext(Dispatchers.IO) {
        val p = pending[correlationId] ?: return@withContext
        val token = mqttToken(force = forceToken)
        val customer = store.get(K_CUSTOMER) ?: throw ApiException("Fernsteuerung nicht eingerichtet.")
        val c = ensureConnected(token, customer)
        val payload = JSONObject()
            .put("access_token", token)
            .put("customer_id", customer)
            .put("correlation_id", correlationId)
            .put("req_date", ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")))
            .put("vin", p.vin)
            .put("req_parameters", p.params)
        Log.i(TAG, "$logId sende ${p.service} ${short(correlationId)} (neues Token erzwungen: $forceToken)")
        try {
            c.publish(REQ_TOPIC + customer + p.service, MqttMessage(payload.toString().toByteArray()).apply { qos = 0; isRetained = false })
        } catch (e: MqttException) {
            Log.w(TAG, "$logId Senden fehlgeschlagen", e)
            throw ApiException("Senden an den Opel-Fernsteuerungsdienst fehlgeschlagen: ${describeMqttError(e)}")
        }
        scheduleIdleDisconnect()
    }

    private suspend fun ensureConnected(token: String, customer: String): MqttClient = mqttMutex.withLock {
        client?.let { if (it.isConnected && connectedToken == token) return@withLock it }
        disconnectInternal()
        Log.i(TAG, "$logId verbinde")
        val c = MqttClient("ssl://$MQTT_HOST:$MQTT_PORT", "", MemoryPersistence())
        val opts = MqttConnectOptions().apply {
            userName = MQTT_USER
            password = token.toCharArray()
            isCleanSession = true
            keepAliveInterval = 120
            connectionTimeout = 20
            mqttVersion = MqttConnectOptions.MQTT_VERSION_3_1_1
            isAutomaticReconnect = false
        }
        c.setCallback(object : MqttCallback {
            override fun connectionLost(cause: Throwable?) {
                Log.w(TAG, "$logId Verbindung verloren: ${cause?.message ?: cause?.javaClass?.simpleName}")
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) {}
            override fun messageArrived(topic: String, message: MqttMessage) = onMessage(topic, String(message.payload))
        })
        // Halb aufgebaute Verbindung nicht offen liegen lassen – sie würde sonst nie geschlossen
        fun fail(step: String, e: Exception): Nothing {
            Log.w(TAG, "$logId $step", e)
            runCatching { if (c.isConnected) c.disconnect(2000) }
            runCatching { c.close() }
            throw ApiException("$step: ${describeMqttError(e)}")
        }
        try {
            c.connect(opts)
        } catch (e: Exception) {
            fail("Verbindung zum Opel-Fernsteuerungsdienst fehlgeschlagen", e)
        }
        try {
            c.subscribe("$RESP_TOPIC$customer/#", 0)
        } catch (e: Exception) {
            fail("Rückmeldungen vom Opel-Fernsteuerungsdienst nicht abonnierbar", e)
        }
        client = c
        connectedToken = token
        c
    }

    private fun onMessage(topic: String, payload: String) {
        if (!topic.startsWith(RESP_TOPIC)) return
        val data = runCatching { JSONObject(payload) }.getOrNull() ?: return
        val id = data.optString("correlation_id").ifBlank { return }
        val p = pending[id]
        var code = data.optString("return_code").ifBlank { data.optString("process_code") }
        Log.i(TAG, "$logId Antwort ${short(id)}${if (p == null) " (fremder Befehl)" else ""}: " +
            "return_code=${data.optString("return_code")} process_code=${data.optString("process_code")} " +
            "reason=${data.optString("reason")} resp_data=${data.optJSONObject("resp_data")}")
        if (code.isBlank()) return

        if (code == "400") {
            if (data.optString("reason") == "[authorization.denied.cvs.response.no.matching.service.key]") {
                code = "not_compatible"
            } else if (p != null && !p.retried) {
                // Token vermutlich ungültig → einmal mit frischem Token wiederholen
                p.retried = true
                _updates.tryEmit(CommandUpdate(id, code, "Token erneuern und erneut senden …", final = false, success = false))
                scope.launch {
                    runCatching { publish(id, forceToken = true) }.onFailure {
                        Log.w(TAG, "$logId Wiederholung von ${short(id)} fehlgeschlagen", it)
                        _updates.tryEmit(CommandUpdate(id, "failed", "Fehlgeschlagen: ${it.message}", final = true, success = false))
                    }
                }
                return
            } else code = "failed"
        }
        if (code == "113") code = "failed"

        val final = code !in IN_PROGRESS
        val success = code == "0" || code == "1"
        val label = describe(code, p?.service, data.optJSONObject("resp_data"), success)
        if (final) pending.remove(id)
        _updates.tryEmit(CommandUpdate(id, code, label, final, success))
    }

    private fun describe(code: String, service: String?, resp: JSONObject?, success: Boolean): String {
        val base = when (code) {
            "0", "1" -> "Erfolgreich ausgeführt"
            "900" -> "Vom Server angenommen"
            "901" -> "Fahrzeug schläft – wird geweckt …"
            "903" -> "An Fahrzeug übermittelt"
            "300", "500", "failed" -> "Fehlgeschlagen"
            "not_compatible" -> "Vom Fahrzeug nicht unterstützt"
            else -> "Status $code"
        }
        if (success || resp == null) return base
        val reason = when {
            service == "/Doors" && resp.has("lock_resp_state") -> when (resp.optInt("lock_resp_state", -1)) {
                2 -> "eine Tür ist offen"
                3 -> "Anfrage abgelehnt"
                5 -> "Schlüssel im Fahrzeug"
                else -> null
            }
            resp.has("error") -> when (service) {
                "/ThermalPrecond" -> when (resp.optInt("error", -1)) {
                    0, 3 -> "Fahrzeug nicht abgestellt"
                    1 -> "läuft bereits"
                    2 -> "Kommunikationsproblem"
                    4 -> "läuft nicht"
                    else -> null
                }
                "/VehCharge", "/VehCharge/state" -> when (resp.optInt("error", -1)) {
                    0 -> "Fahrzeug im Standby"
                    1 -> "Ladung läuft bereits"
                    2 -> "Kommunikationsproblem"
                    3 -> "Fahrzeug nicht abgestellt"
                    else -> null
                }
                "/Horn", "/Lights" -> when (resp.optInt("error", -1)) {
                    0 -> "Fahrzeug nicht abgestellt"
                    1, 2 -> "bitte kurz warten und erneut senden"
                    else -> null
                }
                else -> null
            }
            else -> null
        }
        return if (reason != null) "$base – $reason" else base
    }

    private fun scheduleIdleDisconnect() {
        idleJob?.cancel()
        idleJob = scope.launch {
            delay(5 * 60_000)
            disconnect()
        }
    }

    fun disconnect() {
        scope.launch { mqttMutex.withLock { disconnectInternal() } }
    }

    private fun disconnectInternal() {
        if (client != null) Log.i(TAG, "$logId trenne")
        client?.let { c -> runCatching { if (c.isConnected) c.disconnect(2000) }; runCatching { c.close() } }
        client = null
        connectedToken = null
    }

    // ------------------------------------------------------------------ Tokens

    private suspend fun mqttToken(force: Boolean): String = tokenMutex.withLock {
        val now = System.currentTimeMillis()
        val access = store.get(K_MQTT_ACCESS)
        val expires = store.get(K_MQTT_EXPIRES)?.toLongOrNull() ?: 0
        if (!force && access != null && now < expires - 60_000) return@withLock access

        Log.i(TAG, "$logId hole neues MQTT-Token (erzwungen: $force)")
        val refresh = store.get(K_MQTT_REFRESH)
        val refreshExpires = store.get(K_MQTT_REFRESH_EXPIRES)?.toLongOrNull() ?: 0
        val url = apiUrl("/connectedcar/v4/virtualkey/remoteaccess/token")

        var json: JSONObject? = null
        if (refresh != null && now < refreshExpires) {
            json = runCatching {
                JSONObject(call(url, post = JSONObject().put("grant_type", "refresh_token").put("refresh_token", refresh).toString()))
            }.getOrNull()?.takeIf { it.has("access_token") }
        }
        if (json == null) {
            val otpJson = store.get(K_OTP) ?: throw ApiException("Fernsteuerung nicht eingerichtet.")
            val otp = Otp.fromJson(otpJson)
            val code = try {
                withContext(Dispatchers.IO) { otp.nextCode(http) }
            } finally {
                store.put(K_OTP, otp.toJson())
            }
            json = JSONObject(call(url, post = JSONObject().put("grant_type", "password").put("password", code).toString()))
            if (!json.has("access_token")) throw ApiException("Kein Fernsteuerungs-Token erhalten. Ggf. Fernsteuerung neu einrichten.")
        }
        store.put(K_MQTT_ACCESS, json.getString("access_token"))
        store.put(K_MQTT_EXPIRES, (now + json.optLong("expires_in", 3600) * 1000).toString())
        json.optString("refresh_token").takeIf { it.isNotBlank() }?.let {
            store.put(K_MQTT_REFRESH, it)
            store.put(K_MQTT_REFRESH_EXPIRES, (now + 3L * 24 * 3600 * 1000).toString())
        }
        json.getString("access_token")
    }

    private fun apiUrl(path: String): HttpUrl = ("https://api.groupe-psa.com$path").toHttpUrl().newBuilder()
        .addQueryParameter("client_id", auth.clientId)
        .addQueryParameter("locale", auth.locale)
        .build()

    /** HTTP-Aufruf mit den Headern der MyOpel-App. post == null → GET. */
    private suspend fun call(url: HttpUrl, post: String? = null, extra: Map<String, String> = emptyMap()): String {
        val token = auth.accessToken()
        return withContext(Dispatchers.IO) {
            val b = Request.Builder().url(url)
                .header("Authorization", "Bearer $token")
                .header("User-Agent", "okhttp/4.8.0")
                .header("Accept", "application/hal+json")
                .header("x-introspect-realm", ApiConfig.REALM)
            extra.forEach { (k, v) -> b.header(k, v) }
            if (post != null) b.post(post.toRequestBody("application/json".toMediaType()))
            http.newCall(b.build()).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (!r.isSuccessful) {
                    val err = runCatching { JSONObject(body) }.getOrNull()
                    val msg = err?.let { it.optString("message").ifBlank { it.optString("error_description") } }
                    throw ApiException(
                        "Fernsteuerung: HTTP ${r.code}" + if (!msg.isNullOrBlank()) " – $msg" else "",
                        r.code,
                        err?.optString("error")?.takeIf { it.isNotBlank() },
                    )
                }
                body
            }
        }
    }

    companion object {
        /** Neue Korrelations-ID für einen Befehl (so erzeugt die MyOpel-App sie auch). */
        fun newCommandId(): String = UUID.randomUUID().toString().replace("-", "") +
            ZonedDateTime.now(ZoneOffset.UTC).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS"))

        /**
         * Führt [send] aus und wartet bis zu [timeoutMs] auf die endgültige Rückmeldung zu [id] in [updates].
         * Meldet sich dafür schon vor [send] an (UNDISPATCHED) – [updates] hebt nichts auf.
         */
        internal suspend fun awaitFinal(
            updates: Flow<CommandUpdate>, id: String, timeoutMs: Long, send: suspend () -> Unit,
        ): CommandUpdate? = coroutineScope {
            val answer = async(start = CoroutineStart.UNDISPATCHED) {
                withTimeoutOrNull(timeoutMs) { updates.first { it.correlationId == id && it.final } }
            }
            send()
            answer.await()
        }

        /**
         * Verständliche Ursache eines Fehlers der MQTT-Verbindung. Paho meldet Fehler ohne eigenen Text nur als
         * „MqttException“: Code 0 verpackt einen Netzwerk- oder TLS-Fehler (die eigentliche Ursache steht in
         * [Throwable.cause]), Code 128 heißt „Abo vom Server abgelehnt“.
         */
        internal fun describeMqttError(e: Throwable): String {
            val chain = generateSequence(e) { it.cause }.take(10).toList()
            fun detail(t: Throwable) = t.message?.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
            fun cause(t: Throwable?) = t?.let { " – ${it.javaClass.simpleName}${detail(it)}" }.orEmpty()
            if (chain.any { it is UnknownHostException }) {
                return "Servername $MQTT_HOST nicht auflösbar – keine Internetverbindung, oder ein DNS-Filter bzw. Werbeblocker sperrt ihn."
            }
            if (chain.any { it is SocketTimeoutException }) {
                return "Zeitüberschreitung – vermutlich sperrt das Netz Port $MQTT_PORT (z. B. Gäste- oder Firmen-WLAN). " +
                    "Über mobile Daten versuchen."
            }
            if (chain.any { it is ConnectException }) {
                return "Verbindung zu Port $MQTT_PORT abgelehnt – Opel-Dienst gestört oder Port im Netz gesperrt."
            }
            chain.firstOrNull { it is SSLException }?.let {
                return "TLS-Fehler${detail(it)} – Uhrzeit des Smartphones prüfen; ein VPN, Virenscanner oder Proxy kann die " +
                    "verschlüsselte Verbindung stören."
            }
            val m = e as? MqttException ?: return e.message ?: e.javaClass.simpleName
            val code = m.reasonCode
            return when (code) {
                MqttException.REASON_CODE_SUBSCRIBE_FAILED.toInt() ->
                    "Vom Server abgelehnt – die gespeicherte Kunden-ID passt vermutlich nicht zum Fernsteuerungs-Token. " +
                        "Fernsteuerung neu einrichten, mit dem Konto, unter dem das Fahrzeug läuft."
                MqttException.REASON_CODE_FAILED_AUTHENTICATION.toInt(), MqttException.REASON_CODE_NOT_AUTHORIZED.toInt() ->
                    "Fernsteuerungs-Token abgelehnt (Code $code) – ggf. Fernsteuerung neu einrichten."
                MqttException.REASON_CODE_CLIENT_TIMEOUT.toInt() -> "Keine Antwort vom Server (Zeitüberschreitung)."
                MqttException.REASON_CODE_SERVER_CONNECT_ERROR.toInt() -> "Server nicht erreichbar${cause(m.cause)}"
                MqttException.REASON_CODE_CLIENT_NOT_CONNECTED.toInt() -> "Nicht verbunden – bitte erneut senden."
                MqttException.REASON_CODE_CONNECTION_LOST.toInt() -> "Verbindung abgebrochen${cause(m.cause)}"
                MqttException.REASON_CODE_CLIENT_EXCEPTION.toInt() ->
                    m.cause?.let { "${it.javaClass.simpleName}${detail(it)}" } ?: "Unbekannter Fehler (Code 0)"
                else -> "${m.message} (Code $code)${cause(m.cause)}"
            }
        }

        private const val TAG = "RemoteControl"
        /** Anfang der Korrelations-ID – reicht im Log zum Zuordnen. */
        private fun short(id: String) = id.take(8)
        private const val MQTT_HOST = "mwa.mpsa.com"
        private const val MQTT_PORT = 8885
        private const val MQTT_USER = "IMA_OAUTH_ACCESS_TOKEN"
        private const val REQ_TOPIC = "psa/RemoteServices/from/cid/"
        private const val RESP_TOPIC = "psa/RemoteServices/to/cid/"
        private val IN_PROGRESS = setOf("900", "901", "903")
        private val TOKEN_MUTEX = Mutex()

        private const val K_OTP = "remote_otp"
        private const val K_CUSTOMER = "remote_customer"
        private const val K_MQTT_ACCESS = "mqtt_access"
        private const val K_MQTT_REFRESH = "mqtt_refresh"
        private const val K_MQTT_EXPIRES = "mqtt_expires"
        private const val K_MQTT_REFRESH_EXPIRES = "mqtt_refresh_expires"

        /** Vorklimatisierungs-Programme aus dem Status übernehmen (sonst würden sie überschrieben). */
        fun preconditioningPrograms(status: JSONObject?): JSONObject {
            val programs = JSONObject()
            for (i in 1..4) programs.put("program$i", JSONObject().put("day", JSONArray(List(7) { 0 })).put("hour", 34).put("minute", 7).put("on", 0))
            val list = status.pathObj("preconditioning", "airConditioning")?.optJSONArray("programs")
                ?: status.pathObj("preconditionning", "airConditioning")?.optJSONArray("programs")
            list.objects().forEach { p ->
                val days = p.optJSONObject("occurence")?.optJSONArray("day").strings()
                val (h, m) = ptTime(p.optString("start")) ?: return@forEach
                val slot = p.optInt("slot", 0).takeIf { it in 1..4 } ?: return@forEach
                if (days.isEmpty()) return@forEach
                programs.put(
                    "program$slot",
                    JSONObject()
                        .put("day", JSONArray(listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun").map { if (it in days) 1 else 0 }))
                        .put("hour", h).put("minute", m)
                        .put("on", if (p.optBoolean("enabled")) 1 else 0)
                )
            }
            return programs
        }

        /** "PT22H30M" → (22, 30) */
        fun ptTime(s: String?): Pair<Int, Int>? {
            if (s.isNullOrBlank() || !s.startsWith("PT")) return null
            val h = Regex("(\\d+)H").find(s)?.groupValues?.get(1)?.toInt() ?: 0
            val m = Regex("(\\d+)M").find(s)?.groupValues?.get(1)?.toInt() ?: 0
            return h to m
        }
    }
}
