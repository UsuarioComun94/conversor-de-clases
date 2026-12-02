# Conversor de Clases — Roadmap de cierre v1.0
Fecha: 2026-12-02. Alcance propuesto; criterios congelados antes de medir.

## Principios
- Android ARM64; reconocimiento 100% local, sin backend ni cuenta para archivos locales. Windows es entorno de desarrollo, no de ejecución.
- Parakeet Ultra INT8 + sherpa-onnx 1.13.6 es el candidato congelado. No cambiar pesos, cuantización o motor hasta identificar un fallo P0 que no pueda resolverse con el pipeline. No prometer exactitud absoluta.
- Base real: D:\CU. Conservar APK conocida, hash, versión y resultados. No desinstalar instalaciones con datos sin respaldo. Una única instalación de producto al cerrar.
- P0 indispensable; P1 alcance de producto; P2 post-v1.0. Primero cerrar P0, luego P1. Sin nuevas funcionalidades después de RC.

## Evidencia anterior
- Whisper original: FLEURS es-419, 449 palabras, 13 S + 3 D + 4 I, WER 4,45%, 1914,1 s, 8 bloques, PSS máxima muestreada 959286 KiB. 215,58 s según manifiesto. No es clase continua.
- Whisper QA reconstruido: WER 10,24% con 34 inserciones; corrección posterior no verificada con el mismo benchmark.
- Parakeet: 21,14 s de audio, un bloque en 3,58 s (inferencia, no total); texto con token <unk>. No WER sin referencia. APK UI compilada SHA256 9ED43C0F1704962EF18EBB48B04DD83343C5F28F2E3AFE31AA529106C96D99EB. No certificación de clase larga.
- Proyecto de referencia: Android Gradle Plugin 8.13.2, Kotlin 2.3.0, Gradle 8.13, JDK17, SDK36, minSdk26, target35, ABI arm64-v8a. Verificar contra D:\CU antes de modificar.

## Hitos y puertas
| Hito | Prioridad | Entregable | Puerta de salida |
|---|---|---|---|
| M0 | P0 | Repositorio privado, fuentes reales, inventario y hashes de dependencias, baseline APK y QA | Clone limpio, CI básico verde, build completo local con assets verificadas; baseline sin cambios |
| M1 | P0 | Motor/pipeline: decodificación por streaming, cortes por pausas, tratamiento explícito de tokens desconocidos, continuidad y telemetría | QA01–QA05; conservar referencia, no borrar repeticiones reales, WER y omisiones dentro del umbral |
| M2 | P0 | TXT/audio/ambos, M4A AAC también para pistas no AAC compatibles con decodificador, guardado/compartir, mensajes de error, progreso | QA06–QA10; salidas reproducibles y completas |
| M3 | P0 | Cola durable, cancelar, checkpoints y recuperación, almacenamiento, segundo plano, clase larga y archivo >1 GiB | QA11–QA16; sin OOM/ANR, sin pérdida silenciosa y reanudación explícita |
| M4 | P1 | Selección múltiple/carpeta, enlace Drive público individual y carpeta pública autorizada; descarga local con errores claros; Drive por SAF | QA17–QA20. Sin cuenta nueva obligatoria; si API exige autorización, no evadirla: importación por proveedor Drive como alternativa y documentar restricción |
| M5 | P0 | RC firmado, dos dispositivos físicos, matriz final, release reproducible y notas | Todos P0 y P1 del alcance acordado aprobados; regresión final una vez; firma y hash; sin bloqueantes |
| M6 | P1 | Web estática Render: manual, requisitos, privacidad, versión, enlace de descarga autorizado | QA21; HTTPS y enlaces correctos; ninguna dependencia para transcribir |
| Post-v1 | P2 | Diccionario, más idiomas, otro motor, mejoras visuales no bloqueantes, formato extra | Solo tras cierre v1.0 |

## Criterios cuantitativos propuestos (no resultados)
- FLEURS: mismo audio o reconstrucción comprobada de los 20 WAV originales, mismo orden, referencia y muestras, hash del MP4 archivado. WER <= 5% y omisiones <= 1% (máximo 4 de 449); 0 duplicaciones artificiales de frases verificadas y 0 tokens internos visibles. Si no se dispone del original exacto, declarar comparación de contenido reconstruido, no byte a byte. Reportar WER literal normalizado y ajustes declarados por separado, S/D/I y casos dudosos. No ajustar el motor mirando solo FLEURS.
- Dos clases reales argentinas de 10–15 min con referencias humanas revisadas, una con términos técnicos y ruido moderado. WER <= 10% en cada una, omisiones <= 3%, sin pérdida de bloques ni frases completas. Una se reserva como holdout; no modificar el motor usando sus resultados salvo fallo P0 y nueva evaluación independiente.
- RTF total <= 1 en Edge 40 (tiempo desde inicio del trabajo local hasta TXT listo / duración de audio), objetivo no obligatorio <= 0,5. RAM PSS muestreada <= 2,5 GiB en Edge 40; en dispositivo objetivo de 4 GB, <= 1,8 GiB y sin OOM. Si falla el perfil de 4 GB, declarar requisitos reales o corregir; no anunciar compatibilidad inexistente.
- Una clase de 60–90 min y un archivo >1 GiB (pueden ser el mismo), finalizar; salida completa, progreso coherente, sin fallo, sin llenar disco. Probar segundo plano con pantalla bloqueada, cancelación, reinicio del proceso y reanudación desde checkpoint sin repetir/borrar texto. Android 15 limita ciertos foreground services a 6 h por 24 h; contemplar onTimeout y recuperación.
- 100% de pruebas P0 + P1 acordadas; sin crash/ANR/pérdida de datos, controles de UI sin funciones falsas, archivo vacío o sin audio produce error legible; actualización conserva archivos. Los umbrales se acuerdan antes de correr, no se bajan para que pase una versión.

## Entornos y herramientas
- Windows + PowerShell 7, Android Studio, Kotlin/Gradle Wrapper, JDK17, SDK36, ADB. Ruta D:\CU. Compilar desde el directorio del proyecto y usar códigos de salida reales.
- GitHub: privado al principio, main estable y ramas por incidencia, commits pequeños, Issues con ID QA, PR y CI. No ONNX/APK/AAR/keystore/clases privadas/logcat en Git. Modelo y AAR con URL, revisión, SHA256 y licencia; agregar hash de tokens antes de certificar. GitHub Releases solo APK firmada si <2 GiB y si licencia permite redistribución; repo privado restringe descarga. No publicar claves ni archivos de estudiantes.
- GitHub Actions: Linux/JDK17 para compilación Kotlin/lint/unidades sin pesos. La compilación completa con pesos y la prueba física son puertas separadas. CI inicial es smoke, no certifica motor.
- Python 3 + FFmpeg/ffprobe en Windows: corpus y hashes, WER, audio/formatos. JUnit para lógica; AndroidX Test/Espresso/UI Automator para flujos; adb/logcat/meminfo/batterystats para evidencia. UI Automator o Maestro opcional para selector del sistema. No duplicar herramientas con igual función.
- Dispositivos: Edge 40 8 GB ARM64; segundo Android ARM64 4 GB físico (con acceso autorizado), Android 8+ solo si se demuestra compatibilidad real. Emulador sirve para UI; no certifica rendimiento. Firebase Test Lab opcional para pruebas cortas, cuotas vigentes; no subir grabaciones privadas. No depender de nube para uso de APK.
- Render: sitio estático desde site/ de main, autodeploy solo cambios aprobados; no ejecutar ASR. Revisar cuota y permisos. Sin costos adicionales deliberados; no habilitar facturación ni planes pagos sin aprobación.

## Control de alcance
1. Una ejecución por grupo de casos y versión. Si un caso falla, abrir issue con evidencia, modificar solo causa localizada, repetir ese caso y sus dependientes. No repetir pruebas verdes por rutina en cada parche.
2. Una sola ronda de ajuste inicial del pipeline y hasta una segunda si existe evidencia de P0; luego decisión: aprobar, declarar requisito no cumplido o investigar una causa específica. No rotar modelos por intuición. No declarar terminado si un P0 sigue fallando.
3. RC congelado: una regresión integral final sobre el mismo artefacto firmado, hash registrado. Si cambia código de producto, nueva RC y pruebas afectadas + puerta de regresión; no optimizaciones por métricas ya aprobadas.
4. Registro: ID de caso, commit, APK SHA, versión Android/dispositivo, modelo SHA, fuente audio SHA, duración audio real, total y tiempo inferencia, WER S/D/I, PSS muestreada, evidencia y PASS/FAIL/BLOCKED. No usar un archivo de otra ejecución como resultado nuevo.

## Bloqueantes actuales
- No hay acceso directo a D:\CU ni al ADB desde ChatGPT. La copia exacta compilada debe subirse desde Windows.
- FLEURS MP4 no aparece en ruta esperada. Buscar en teléfono/Windows, verificar contra manifiesto anterior, reconstruir de WAV originales si no existe. No generar una nueva muestra aleatoria.
- Falta segunda referencia de clase real y segundo teléfono de pocos recursos. Falta verificar licencias y redistribución del modelo convertido, firma estable y tamaño final APK.
- No se ha creado repo ni servicio Render para este producto. No publicar demo como descarga estable antes de RC.
