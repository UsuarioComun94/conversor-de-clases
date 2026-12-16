# QA15: espacio de salida y conservación del último archivo válido

Candidato de desarrollo sobre `ba35a492af1367daa00e99e313bd8419cee5ef8a` (QA14). No cambia el formato ni el comportamiento de recuperación del journal, no incorpora la rama independiente de recodificación QA08 y no cierra QA15.

- TXT: antes de escribir se comprueban espacio para UTF-8, margen de 16 MiB y, en el primer TXT de un proceso nuevo, espacio adicional para conservar el resultado anterior. El destino se reemplaza atómicamente solo tras escribir y sincronizar un temporal en la misma carpeta. Las partes silenciosas no marcan un TXT anterior como resultado actual.
- M4A: se muxea a un temporal junto al destino, sin borrar el audio anterior ni copiar dos veces el mismo M4A. Antes de empezar se comprueba el margen; mientras escribe se comprueban espacio y una estimación de tablas del contenedor a intervalos acotados y antes de finalizar. Se comprueban cancelación, resultado no vacío y margen antes de reemplazar. Una falla de espacio o de muxado puede degradar a TXT en Ambos, pero no permite mostrar el M4A anterior como nuevo. El margen no reserva espacio al sistema ni garantiza el crecimiento de MediaMuxer.
- La interfaz permite guardar, copiar o compartir solo el resultado marcado como actual para el modo activo. Resultados que existían sin la nueva confirmación se conservan físicamente, pero no se presentan como resultados de una corrida nueva. No se modifican documentos ya exportados ni permisos de URIs ya cedidas. El destino externo de SAF no admite una comprobación portable de espacio o reemplazo atómico en todos los proveedores; esta guarda aplica a archivos locales de la app.
- No se borran temporales ajenos ni se promete recuperación automática tras una parada dura. Tampoco se valida Android `onTimeout` ni se ejecuta el muxer nativo en la prueba JVM.

## Evidencia
Compilación aislada de Kotlin 2.3.0, objetivo JVM17, Android SDK 36, clases del AAR sherpa-onnx 1.13.6 (SHA-256 `0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698`) y stub de recursos. JUnit 4.13.2: siete controles nuevos de espacio, UTF-8, preservación, cancelación, fallas, finalización y reprobe, más siete controles del journal QA14. No Android, no APK de entrega y matriz formal 0/22.

## Prueba nativa pendiente
Usar una instalación de QA separada con una muestra sintética AAC, sin llenar ni modificar el almacenamiento de uso normal. En un entorno de prueba controlado y con una salida previa verificada, forzar por separado rechazo inicial, agotamiento durante el muxado y cancelación antes de publicar; comprobar huella del archivo previo y ausencia de opción para presentarlo como nuevo. Repetir en ambos modos, probar salida válida sin presión y comprobar espacio, `onTimeout` y reinicio con instrumentación.


## Candidato de recuperación de espacio
Ver [QA15_19_ABANDONED_STAGES.md](QA15_19_ABANDONED_STAGES.md). Limpieza bajo lease de temporales abandonados del trabajo actual, con conservación de resultados confirmados. Host aprobado; Android pendiente.
