# QA14/17 — integración de cola en Android

Servicio no exportado QueueService, iniciado explícitamente desde QueueActivity, notificación con parada, wake lock y límite Android. Lease de proceso único para extracción antigua, ASR antiguo y cola; no se libera al destruir el servicio hasta que retorna el trabajador. Reconciliación de RUNNING a INTERRUPTED con lease libre, reanudación desde journal cuando existe, cancelación terminal y reintento con UUID nuevo. UI de archivos/carpetas, modo, estado individual, inicio/parada, reanudación, cancelación y exportación SAF de resultados completos por UUID. No modifica modelo ni introduce candidato M1. No se habilita exportación de parciales de cola todavía (se preservan en disco); la ruta antigua conserva su comportamiento. La exportación usa el proveedor autorizado y no acredita Drive real. No se solicita INTERNET ni credenciales.

Implementación revisada estáticamente, pendiente de compilación Android y validación agrupada. Sin PASS QA14/17/20, no se garantiza ausencia de carreras, recuperación tras muerte real ni rendimiento. Reintentos completos preservan historial, no reusan checkpoint de cancelados/fallidos; interrupciones sí. El lease es intraproceso y depende del manifest sin procesos separados. La app no arranca automáticamente tras reboot; usuario reanuda desde pantalla. No se despachó CI ni se fusionó main.

## Revisión y comprobación de persistencia
Pausar desde UI/notificación conserva trabajo INTERRUPTED y permite reanudar journal; cancelación explícita de pendiente/interrumpido es terminal y reintento crea nuevo UUID. Exportación SAF de parciales de trabajos detenidos requiere confirmación y sufijo -parcial, lease durante copia y revalidación de estado; no presenta archivos de FAILED/CANCELLED como válidos. Exportación de completados sigue por UUID, no toca otros resultados. La UI solo intenta reconciliar RUNNING cuando existe un trabajo en ese estado. Limpieza del servicio legado se serializa en el hilo principal antes de liberar lease. No garantiza recuperación de todo cierre abrupto ni escritura atómica en proveedor SAF remoto; resultado local preservado si falla copia. No se solicita red; Drive disponible solo como proveedor SAF. Importación de enlaces directos QA18/19 pendiente.

Prueba nueva realmente ejecutada en Kotlin/JVM 1.9.0 / OpenJDK 21.0.12.1: `QUEUE_LIFECYCLE_HOST_PASS: exclusive lease, interruption, journal, retry isolation, duplicate guard, incomplete result rejection`. Se verificaron blobs del núcleo 0a36c48b0fa1c92642554231f49c439235bd86fa y lease 8e889c146a15c13bf3a8582174df027be88a6898 contra los archivos compilados; harness a4cdd2be32b47568bf5c2a9507af2e9876055a7d. Ocho contendientes reales, un titular. No equivale a ejecución de servicio Android.

```bash
kotlinc app/src/main/java/com/conversor/clases/{PersistentJobQueue,ExecutionLease}.kt qa/local/QueueLifecycleHostCheck.kt -include-runtime -d /tmp/queue-lifecycle.jar
java -jar /tmp/queue-lifecycle.jar
```

El resto de las modificaciones fue revisado estáticamente, no compilado en Android. Se conservan los requisitos QA14/17/20 y main sin cambios de producto.
