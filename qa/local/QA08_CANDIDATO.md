# Candidato P0 QA08: M4A no-AAC

Rama de trabajo aislada. No se fusionó a main, no se lanzó GitHub Actions y no se verificó una APK en Android. Ejecutar M1.1 de la rama baseline `qa/m1-pipeline-corpus` antes de cambiar el candidato de producto.

## Cambios preparados
- Pista AAC compatible: conserva el remux original sin recodificación.
- Si no hay pista AAC, usa el decodificador Android existente y lleva PCM por tramos de hasta cuatro segundos a un encoder AAC-LC. Salida orientada a voz: mono, 16 kHz. Solo se escriben muestras realmente decodificadas, no el padding de ASR; los tiempos se calculan con la cuenta acumulada de muestras.
- Solicitud de cancelar durante decodificación y codificación, límites de espera de códec, liberación de buffers y publicación atómica en la misma carpeta. El temporal no se ofrece como resultado. Los guardados en SAF previos no se alteran.
- Evita ofrecer a través de «Compartir» un tipo que no se produjo en el modo actual. QA09 completo sigue pendiente.

## Comprobaciones realizadas
- Compilador Kotlin 2.3.0 con objetivo JVM 17, JDK disponible en el host (21), Android SDK 36 oficial (`platform-36_r02.zip`) y clases del AAR sherpa-onnx 1.13.6 verificado por SHA256. Stub únicamente de IDs de recursos que normalmente genera AGP; no se generó APK en este paso.
- JUnit 4.13.2, 3/3 pruebas **nuevas**: saturación PCM16, tiempos absolutos y exclusión de padding/límites. Esto no prueba MediaCodec, MediaMuxer, duración real ni compatibilidad con dispositivos. No se repitió el smoke previo.

## Antes de cerrar QA08/QA09
1. Correr en Android con `NoAAC_QA.mkv` de las fixtures locales, AAC base y variantes de cancelación. Confirmar decodificador real, AAC-LC M4A válido con ffprobe/reproducción, duración frente a la fuente, ningún falso éxito para entradas no compatibles y ningún archivo inválido visible en cancelación. Probar también guardar/compartir en los tres modos. La fixture base PCM puede requerir un perfil Android cuyo extractor reconozca PCM en Matroska; usar un formato no-AAC adicional compatible si no lo reconoce, sin declarar soporte universal.
2. Los workflows antiguos de smoke incluyen un ancla de integridad de `app/src/main` para la baseline anterior. **No despachar ese smoke en esta rama** para hacer pasar la nueva versión: usar la puerta local/instrumentada correspondiente con APK y hash de este candidato.
