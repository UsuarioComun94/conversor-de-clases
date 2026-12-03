# Plan QA remoto — v1.1
Complementa ROADMAP.md y MATRIZ_QA.csv; conserva los 22 casos y sus umbrales. No acredita resultados nuevos ni cambia el producto.

## Orden de ejecución
1. CI existente (17 unidades, Lint 0 errores): aprobado para el código Android de la APK M0; no repetir por cambios documentales.
2. Preflight ARM64: runner estándar privado, arquitectura, /dev/kvm accesible, SDK y emulador nativo, catálogo de imágenes ARM64, espacio libre. Si falta cualquier requisito, detener y registrar BLOCKED, sin cambiar ABI ni ejecutar una prueba equivalente ficticia.
3. Si preflight permite avanzar, preparar arranque AVD ARM64 y validar adb, ABI, API, almacenamiento. Después construir APK QA con los pesos fijados y SHA256 verificados, o usar exactamente la APK M0 si se transfiere de forma autorizada. No confundir un rebuild firmado distinto con el hash M0. No redistribuir pesos ni APK públicamente. Mantener artefactos privados, retención mínima.
4. Ejecutar QA04–QA10, QA12–QA15 en Android virtual según prerrequisitos, con fixtures no privados, registrar salida y logs. QA01–QA03 requieren referencias y corpus autorizados; QA01 sigue bloqueado por audio original ausente. El material de clase privado no se sube a nube por defecto.
5. QA11 y QA16 se completan en hardware físico; Edge 40 para su umbral propio y dispositivo ARM64 real de 4 GB para el suyo. Un emulador con RAM limitada no sustituye ese equipo. QA22 necesita RC firmada y actualización física.
6. M4, M6: probar cuando funcionalidades e infraestructura existan; QA20 requiere proveedor Drive autorizado y cuenta de prueba. No usar credenciales personales en CI.

## Límites operativos
- No habilitar facturación, runners grandes, publicar repositorio, subir grabaciones privadas, almacenar claves de firma ni cambiar pesos o ABI. Preflight manual con confirmación explícita de cuota disponible; timeout 5 min, sin descargar imagen ni modelo. No repetir si resulta bloqueado sin resolver la causa.
- Firebase Test Lab es alternativa condicionada a proyecto autorizado, plan sin cobros, cuota y compatibilidad con tamaño APK (986860114 bytes), duración y ABI. No se ha configurado ni probado. Verificar límites antes de transferir binarios.
- Cada resultado registra ID, commit, hash APK/modelo/fixture, entorno/ABI/API, duración, estado PASS/FAIL/BLOCKED, logs y métricas aplicables. Un resultado parcial de unidad no aprueba un caso funcional.
- APK M0 local: commit e2641a3f55df04dc117e5ed8c32c447b5c51f600; SHA256 fb75f68f360a46612f7ad132da17c4c83421770c314a484c98cdec216896a4a9. Referencia y segmentos FLEURS localizados en D:\Descargas\Conversor_Roadmap_v1\referencia_fleurs_local, audio pendiente. ADB sin dispositivo en último diagnóstico.

## Fuentes de viabilidad
- https://github.blog/changelog/2026-01-29-arm64-standard-runners-are-now-available-in-private-repositories/
- https://developer.android.com/studio/run/emulator-acceleration
- https://firebase.google.com/docs/test-lab/usage-quotas-pricing

Estado: matriz reorganizada; entorno Android x86 con traducción ARM64 acreditado para arranque, inferencia pendiente.

## Incidencia de infraestructura: ARM64 nativo
- Run 47019566204 (https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47019566204): BLOCKED, host aarch64 y 34 GB libres, KVM no accesible, emulador y sdkmanager ausentes. No repetir sin cambio de entorno.
- Alternativa: workflow manual qa-arm-translation.yml, Ubuntu x86_64, API 35 google_apis x86_64, timeout 15 min, confirmación de cuota. Verifica arranque y propiedades ABI/native bridge sin APK ni pesos. Referencia comunitaria: https://github.com/ReactiveCircus/android-emulator-runner/issues/458. Un resultado positivo no garantiza JNI sherpa ni rendimiento; siguiente puerta es ejecución real. Si falla, evaluar Test Lab antes de transferir APK. No cambiar ABI del producto ni umbrales.

## Preflight de traducción aprobado
- Run 47095124777, commit f4bba3b49a8ff852b327ace3037b01dd54a262a5: SUCCESS; KVM, API 35, ABI x86_64,arm64-v8a, libndk_translation.so, 3072 MB RAM configurada, 5.0 GB libres en /data, arranque 53.821 s. Evidencia: https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47095124777.
- Siguiente puerta: workflow qa-parakeet-smoke.yml manual, cuota confirmada, timeout 30 min. Reutiliza la configuración validada con 4096 MB RAM para prueba de traducción; no certifica dispositivo físico de 4 GB. Descarga dependencias fijadas de origen, verifica SHA256 y assets empaquetados, construye APK QA separada y APK instrumental; no publica binarios. Verifica instalación, carga JNI, modelo e inferencia directa en muestra sintética no privada. Frase fija: Esta es una prueba de transcripción de audio. Aceptación smoke: al menos 2 de 3 palabras objetivo (prueba/transcripción/audio) y código de instrumentación exitoso. Registra hash de muestra y APK, tiempos y salida. No es WER ni validación del pipeline UI/servicio. La APK reconstruida no es el binario M0 exacto; conservar M0 local sin cambios. La modificación del runner de instrumentación se aplica únicamente a la copia efímera de CI. No ejecutar sin cuota confirmada; no usar clases reales ni publicar pesos. No repetir preflight aislado. No se ha ejecutado este workflow nuevo.

## Incidencia smoke 47102183004
- Intento 1: APK y APK instrumental compiladas (65 tareas, BUILD SUCCESSFUL), AAR y cuatro archivos del modelo verificados por SHA256; assets de APK contrastados. SHA APK QA: 5f5e17b73713522b409bd14263b6b011436defbe5b346479b9f66231dc56ecd3. Fixture PCM: 0fba148bcafe6713541c702b90e216f65fa401f08a4704d11dc7ca2718b08cbf. Fallo en paso de arranque antes de instalar imagen; exit 1 sin diagnóstico de la comprobación exacta. Hipótesis: espacio insuficiente tras build (no confirmado). No se ejecutó inferencia.
- Mitigación: comprobar arquitectura/KVM antes de descargar pesos, conservar ambas APK y liberar intermediarios y copias temporales de pesos tras verificar assets; conservar el límite de 8 GiB por filesystem; registrar espacio y mensajes explícitos de fallo, línea de error y errores del emulador. No modificar app ni umbral de aceptación. La ejecución original en su segundo intento utiliza el commit anterior; la corrección requiere dispatch nuevo si sigue fallando. Pendiente validación real.

## Incidencia de espacio confirmada: smoke 47103563529
- https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47103563529: compilación, hashes y limpieza aprobados. El host comenzó con 12 GiB libres, quedó con 6.9 GiB después de compilar y 9.8 GiB tras limpiar. Después de instalar la imagen, el emulador rechazó crear userdata: Available 5567.04 MB, need 7372.80 MB. No se instaló la APK ni ejecutó inferencia.
- Corrección P0: reserva de 20 GiB antes de compilar y 10 GiB en el filesystem del AVD después de instalar la imagen; liberación condicional de toolchains no utilizadas exclusivamente en runner Linux efímero hospedado por GitHub. NDK solo después de compilar si sigue faltando espacio. Sin tocar APK, modelos, memoria virtual, partición userdata ni criterios de aceptación; si no alcanza, BLOCKED_STORAGE explícito. No se han autorizado runners de pago. Pendiente validación en una ejecución nueva.
