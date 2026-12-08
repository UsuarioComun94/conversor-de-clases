# Conversor de Clases

Aplicación Android para convertir clases a texto y audio mediante reconocimiento local, sin backend de transcripción ni cuenta para archivos locales.

**Estado al 3 de diciembre de 2026:** versión 0.2 experimental. Compilación reproducible y prueba instrumental del motor Parakeet aprobadas; pipeline completo, calidad, estabilidad, integración Drive y release todavía pendientes. No es una descarga estable.

## Roadmap y evidencias

- [Protocolo de continuidad y respaldo](docs/PROTOCOLO_CONTINUIDAD.md) — GitHub como fuente de verdad, desarrollo desde Linux Mint y verificación obligatoria.

- [Roadmap de precisión ASR](docs/ROADMAP_PRECISION.md) — minimización de errores, evaluación y experimentos controlados.
- **[Roadmap completo hacia v1.0](docs/ROADMAP.md)** — estado por hito, tareas pendientes, criterios de aceptación y orden de ejecución.
- [Matriz de 22 casos QA](qa/MATRIZ_QA.csv) — casos formales y entornos de prueba.
- [Plan y evidencias de QA remoto](qa/PLAN_QA_REMOTO.md) — infraestructura, incidentes y smoke aprobado.
- [Compilación limpia M0](qa/M0_EVIDENCIA.md) e [inventario de dependencias](docs/DEPENDENCIAS.md).

## Estado técnico

Android ARM64 (minSdk 26 configurado, compatibilidad física pendiente), Kotlin, Gradle Wrapper, JDK 17, Parakeet Ultra INT8 y sherpa-onnx 1.13.6. CI inicial: 17 unidades aprobadas, Lint 0 errores. [Smoke remoto aprobado](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47104877250): Android 15 x86_64 con traducción ARM64, transcripción exacta de una frase sintética. No acredita calidad general ni velocidad en hardware físico.

El siguiente paso es probar el flujo multimedia local completo y verificar TXT y M4A. La APK requiere modelos con hashes fijados; no se incluyen binarios ni pesos en el repositorio. La redistribución de APK/modelo depende de revisar licencias y aprobar la release firmada. `site/` contiene una página estática inicial, no un servidor de reconocimiento ni un despliegue certificado.
