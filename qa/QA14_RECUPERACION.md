# QA14 · candidato de recuperación de TXT por JobId

Base `764db672c9875edfbc6a3fc527cd4f8e9f85422f` (protección de almacenamiento QA15). La rama no fusiona candidatos independientes como QA08 y no modifica los workflows. No se certificó QA14 Android ni se desplegó nada.

## Qué hace el candidato

- Los modos Texto y Ambos capturan checkpoints cuando el proveedor SAF permite un permiso de lectura persistente. El servicio calcula SHA-256 del contenido con buffer acotado, registra la URI identificada, el modo y la versión del pipeline en almacenamiento privado. Una URI no persistente sigue siendo transcribible mientras la app tenga acceso, pero no promete recuperación. No se conectan cuentas, no se depende de servidores.
- Cada bloque se confirma con índice y frame final acumulado; conserva texto exacto incluso cuando dos bloques legítimos repiten palabras. El journal escribe un temporal, sincroniza su contenido y hace reemplazo atómico en la misma carpeta. El TXT visible en la app se reconstruye a partir del estado confirmado; si hubo muerte del proceso entre el journal y el TXT no se vuelve a inferir ese bloque.
- Desde inicio, «Reanudar última transcripción» solicita al servicio reabrir el último JobId. Se valida permiso, huella SHA-256 y versión de pipeline; se decodifica desde el inicio para mantener fase de remuestreo y cortes, comprobando los límites anteriores antes de inferir bloques nuevos. No saltamos muestras vía seek. La recuperación devuelve solo TXT: no mezcla el M4A global de otro trabajo.
- Distintos trabajos tienen snapshots independientes; **no hay cola de varios trabajos**, reintento automático al iniciar Android, recuperación de M4A ni selector de trabajos antiguos. Solo se ofrece el último; no se eliminan datos ni snapshots viejos automáticamente. El registro tiene límites de 8 MiB y 4096 segmentos por trabajo. Verificar disco, retención y proveedor SAF antes de release; archivos remotos modificados durante lecturas simultáneas y corte de energía físico no se certifican.

## Lo verificado en host

Compilación Kotlin 2.3.0, JVM target 17, SDK oficial Android 36, clases del AAR sherpa-onnx 1.13.6 fijado y stub exclusivo de recursos generados por AGP. Siete JUnit del journal: reapertura independiente; idempotencia, secuencia y frames; interrupción simulada antes del reemplazo; corrupción e ID cruzado; cierre; relectura de fronteras comprobadas; aislamiento entre trabajos y URI local no permitida. No es una APK montada en Android ni una prueba física de apagado.

## Puerta Android pendiente (no repetir el smoke aislado)

1. Instalar la APK QA con este commit y pesos fijados en un emulador o equipo **desechable y autorizado**. Crear MP4 sintético con voz durante más de 60 s y texto por bloque distinto, con una repetición intencional; entrar por «Elegir video» y SAF local. Registrar APK/hash, versión Android y hash de entrada.
2. Hacer una ejecución de referencia del flujo sin interrupción. En otra ejecución nueva, tras confirmar el segundo bloque, detener el proceso QA (o reiniciar Android), reabrir y usar «Reanudar última transcripción». Comprobar que los primeros dos bloques confirmados no reaparecen como `BLOQUE_INICIO` y que el TXT final coincide con el control sin pérdidas ni duplicaciones. Verificar persistencia de URI tras reinicio.
3. Probar con origen borrado, modificado, permiso revocado y registro corrupto; estado legible, sin usar otro origen ni sobrescribir salidas de otros trabajos. Probar Texto y Ambos: el reanudado ofrece TXT pero no un M4A ajeno; guardar mediante SAF y volver a abrirlo. Verificar cancelación y segunda restauración; conservar log y evidencia por JobId.
4. Solo después cerrar la implementación de la cola múltiple y ejecución Android del criterio QA14. Registrar por separado reinicio, pérdida de proceso y restricciones de segundo plano. No activar el workflow histórico que protege `app/src/main` de la baseline.
