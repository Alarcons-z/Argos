# ARGOS Server (etapa 1)
Compilar sin instalar nada: sube esta carpeta a un repositorio PRIVADO de GitHub -> pestaña Actions -> "Build APK" -> descarga el artefacto `argos-server-apk`.

Prueba rápida (mismo Wi-Fi), sustituye IP y TOKEN:
  curl -H "Authorization: Bearer TOKEN" http://IP:8443/api/status
  SHA=$(sha256sum foto.jpg | cut -d' ' -f1)
  curl -X PUT -H "Authorization: Bearer TOKEN" --data-binary @foto.jpg "http://IP:8443/api/upload?name=foto.jpg&sha256=$SHA"
  curl -H "Authorization: Bearer TOKEN" http://IP:8443/api/files

Pendiente: HTTPS propio y QR (etapa 2), cliente (etapa 3).
