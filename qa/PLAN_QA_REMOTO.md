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

Estado: matriz reorganizada; ejecución remota no acreditada.

## Incidencia de infraestructura: ARM64 nativo
- Run 47019566204 (https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47019566204): BLOCKED, host aarch64 y 34 GB libres, KVM no accesible, emulador y sdkmanager ausentes. No repetir sin cambio de entorno.
- Alternativa: workflow manual qa-arm-translation.yml, Ubuntu x86_64, API 35 google_apis x86_64, timeout 15 min, confirmación de cuota. Verifica arranque y propiedades ABI/native bridge sin APK ni pesos. Referencia comunitaria: https://github.com/ReactiveCircus/android-emulator-runner/issues/458. Un resultado positivo no garantiza JNI sherpa ni rendimiento; siguiente puerta es ejecución real. Si falla, evaluar Test Lab antes de transferir APK. No cambiar ABI del producto ni umbrales.
