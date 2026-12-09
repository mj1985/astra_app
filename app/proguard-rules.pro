# R8-Regeln für den Release-Build der Handy-App.
# Die meisten Bibliotheken (OkHttp, Coil, WorkManager, Compose, Play Services) bringen ihre Regeln selbst mit.

# Keine Umbenennung: Die App ist quelloffen, es gibt nichts zu verbergen. So bleiben Stacktraces
# und Logs lesbar, ohne mapping.txt aufzuheben. Entfernen und Optimieren laufen trotzdem.
-dontobfuscate

# Paho MQTT (Fernsteuerung) lädt Netzwerkmodule per ServiceLoader (META-INF/services),
# den Logger und die Meldungstexte per Class.forName bzw. ResourceBundle – nichts davon sieht R8.
-keep class org.eclipse.paho.client.mqttv3.** { *; }
