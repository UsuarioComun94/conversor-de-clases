# M6 — preparación estática, sin despliegue

El sitio conserva el HTML inicial y añade documentación preliminar de uso, privacidad y un manifiesto release.json sin URL de descarga. El manifiesto no es un certificado ni actualiza automáticamente una release. No se publica el ZIP/APK de Actions. QA21 sigue pendiente.

Configuración prevista para Render: sitio estático conectado al repositorio, directorio de publicación site, sin servicio de backend, sin secretos y sin pesos. Elegir la rama autorizada al desplegar. No se crea servicio ni se autoriza coste. Antes de publicar: verificar HTTPS, navegación móvil, metadatos de versión, instrucciones de instalación, política de privacidad definitiva y hash de la APK firmada que haya pasado la matriz QA. Solo tras aprobación expresa del titular modificar release.json y mostrar un enlace a GitHub Releases. Mantener los tres campos de aprobación false hasta contar con evidencia y autorización. No se declara despliegue ni revisión visual.
