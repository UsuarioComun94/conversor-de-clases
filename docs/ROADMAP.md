# Conversor de Clases — Roadmap hacia v1.0
Actualización: **2026-12-03** (Argentina). Revisión documental 1.2; versión del producto: 0.2 experimental. Los criterios originales se conservan. No es una release estable.

## Estado ejecutivo

**M0 cerrado como puerta de compilación. M1 en curso: motor acreditado con una muestra sintética, pipeline completo y calidad pendientes.** M2–M6 no certificados. No existe porcentaje global fiable de avance. Matriz formal: 0/22 casos completos aprobados; QA01 bloqueado por corpus y 21 pendientes. Las 17 unidades, el preflight y el smoke son evidencias parciales/independientes, no equivalen a aprobar casos de la matriz.

| Hito | Estado al 03/12 | Próxima puerta |
|---|---|---|
| M0 — Base reproducible | Aprobado | Preservar baseline y hashes |
| M1 — Motor y calidad | Parcialmente verificado | Pipeline multimedia real; QA01–05 |
| M2 — Salidas | Implementación parcial, sin certificar | QA06–10 y conversión no AAC |
| M3 — Durabilidad | Implementación parcial, sin certificar | QA11–16, cola/checkpoints y hardware |
| M4 — Importación Drive/local | Pendiente | QA17–20 |
| M5 — Candidato de release | Pendiente | QA22, regresión final, firma/licencias |
| M6 — Distribución web | HTML base existente, despliegue no acreditado | QA21 |

**Trabajo inmediato P0:** prueba integrada desde un MP4 de voz sintética hasta TXT y M4A, usando el servicio y las rutas reales de la aplicación; no repetir el smoke aislado. Después cerrar los casos de calidad y los formatos/errores pendientes. No iniciar P2.

## Evidencias verificadas a la fecha

| Evidencia | Resultado | Límite |
|---|---|---|
| [CI 47002469028](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47002469028) | Kotlin, 17/17 JUnit, Lint 0 errores y 22 advertencias | Sin pesos ni ejecución ASR |
| [M0 local](../qa/M0_EVIDENCIA.md) | Clon limpio, APK 986860114 bytes y hash verificado, assets contrastados | Evidencia de Windows reportada; no certifica runtime |
| [Preflight 47095124777](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47095124777) | Android 15, API 35, x86_64 con ARM64 anunciado y libndk_translation.so | Traducción, no hardware ARM nativo |
| [Smoke 47104877250](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47104877250) | ASR_SMOKE_PASS; APK e instrumentación instaladas, 3/3 palabras objetivo | Una frase, invocación directa del motor |

Muestra sintética: «Esta es una prueba de transcripción de audio.» Resultado idéntico, WER 0% solo para esa muestra. Audio 3.52675 s, carga 19.469 s, inferencia 15.152 s, RTF de inferencia 4.296 (no RTF total). No extrapolar a corpus ni a Motorola. El problema de espacio del runner quedó resuelto en este run (22 GiB antes de build y ~15.4 GiB antes de arranque). APK QA reconstruida SHA256 `e5155db24bf617594dd5a31f4398f37d5f44b458c1d41aba4576772e7da49134`; distinta de M0. Más detalles y hashes en [plan QA remoto](../qa/PLAN_QA_REMOTO.md).

## Backlog de ejecución y aceptación

### M0 — Base reproducible (cerrado)
- [x] Fuentes, versiones y dependencias fijadas; clon limpio y APK completa verificados.
- [x] CI de compilación, Lint y unidades; inventario de hashes incluido tokens.
- [x] Entorno remoto x86_64 con traducción ARM64 y smoke funcional del motor. ARM64 nativo en runner descartado por falta de KVM; no repetir su diagnóstico.
- [ ] Mantener integridad de baseline, revisar advertencias de Lint por impacto real antes de RC (no actualizar toolchain sin causa).

### M1 — Pipeline y calidad (P0)

Complemento específico desde 2026-12-08: [roadmap de precisión ASR](ROADMAP_PRECISION.md), con subtareas PREC01–PREC13, objetivos avanzados no vinculantes, protocolo de evaluación y optimización sin modificar las puertas vigentes.
- [x] Motor Parakeet Ultra INT8 con sherpa-onnx inicializado e inferencia breve acreditada en Android remoto.
- [ ] **M1.1 / siguiente:** crear fixture sintético MP4 AAC, ejecutar entrada local real con URI persistente, verificar extracción, remuestreo mono 16 kHz, segmentación y transcripción a TXT; comprobar salida y log de segmentos. Ejecución separada del smoke directo; no dar por probado el flujo UI por invocar solo el motor.
- [ ] M1.2 / QA04–05: silencio/ruido, palabras en límites de segmentos, repeticiones legítimas, tokens internos/UTF-8; validar continuidad y telemetría. Revisar cortes por pausas y política de solapamiento aplicada por el servicio; no borrar palabras reales para mejorar WER.
- [ ] M1.3 / QA01: recuperar audio FLEURS de referencia o reconstruir 20 WAV originales en orden comprobado; conservar manifiesto, hashes y referencia de 449 palabras. Medir S/D/I y WER con criterios de abajo.
- [ ] M1.4 / QA02–03: dos clases argentinas de 10–15 min con referencias humanas y consentimiento; reservar holdout, evaluar ambas independientemente. Si el audio es privado, ejecutar en dispositivo autorizado, no nube.
- [ ] Puerta: QA01–05 aprobados, sin pérdida ni tokens visibles; ningún cambio de motor salvo evidencia P0 no resoluble en pipeline.

### M2 — Conversión, UI y exportación (P0)
- [ ] QA06–07: validar modos Texto y Audio con entrada AAC; TXT completo, UTF-8, M4A válido y duración equivalente por ffprobe/reproducción.
- [ ] QA08: implementar decodificación y recodificación a AAC para pistas no AAC compatibles. Actualmente se extrae directamente AAC; no anunciar soporte general hasta probarlo. Sincronizar cancelación, archivos temporales y errores.
- [ ] QA09: modo Ambos, dos archivos correctos, guardar mediante SAF local, compartir, nombres seguros, evitar sobrescritura y mezcla de resultados; probar selector real y reapertura.
- [ ] QA10: video sin audio, archivo corrupto, pista cifrada/códec no soportado, permisos y errores legibles; sin salidas falsas ni crash.
- [ ] Puerta: QA06–10 aprobados; la prueba integrada M1.1 aporta evidencia, pero no reemplaza cada caso.

### M3 — Segundo plano, durabilidad y rendimiento (P0)
- [ ] QA11: clase 60–90 min y archivo >1 GiB, almacenamiento y tiempos medidos; sin ANR/OOM/pérdida de contenido.
- [ ] QA12–13: pantalla bloqueada, notificación, retorno a UI, cancelación segura de ASR/extracción y recuperación del TXT parcial. Servicio, estados y guardado parcial ya existen; validar comportamiento real.
- [ ] QA14: implementar cola persistente, ID de trabajo, referencia a origen, checkpoint por segmento y recuperación tras muerte de proceso/reinicio. Evitar repetir/borrar bloques y conservar cada resultado; resolver permisos URI persistentes. El estado y TXT parcial actuales no equivalen a reanudación durable.
- [ ] QA15: medir espacio real de instalación y copia de pesos, prever espacio de salida, fallar sin pérdida ante disco lleno; validar onTimeout de servicio y recuperación. No eliminar resultados del usuario.
- [ ] QA16: certificación offline, Edge 40 y segundo ARM64 físico 4 GB; medir RTF total, PSS muestreada y estabilidad con criterios originales. Android traducido no sustituye hardware.
- [ ] Puerta: QA11–16 aprobados en entornos apropiados, cola/checkpoints probados y requisitos mínimos sustentados.

### M4 — Importación local múltiple y Drive (P1)
- [ ] QA17: selección de varios archivos y carpetas mediante SAF; cola con errores aislados, cada archivo exactamente una vez; estado y resultados individuales.
- [ ] QA18: enlace público individual autorizado; validar URL, descarga local, hash, progreso, cancelación y errores, después ASR offline. Actualmente el manifest no declara INTERNET; habilitar red solo cuando el flujo lo requiera, sin trasladar ASR al servidor.
- [ ] QA19: carpeta pública autorizada, enumeración/descarga de archivos compatibles, deduplicación y permisos denegados; no eludir restricciones ni exigir una cuenta externa para archivos locales. Si el proveedor exige autorización, usar SAF y documentar el límite.
- [ ] QA20: exportar TXT/M4A a proveedor Drive vía SAF con cuenta de prueba autorizada; verificar archivos abiertos desde Drive. No almacenar credenciales personales en CI.
- [ ] Puerta: QA17–20 aprobados; importación con red separada del procesamiento local.

### M5 — Release candidate (P0)
- [ ] Revisar licencias de aplicación, sherpa-onnx y modelo convertido, avisos y permisos de redistribución. No publicar pesos/APK hasta acreditar licencia y atribución.
- [ ] Preparar firma de release estable, custodia privada de claves y reproducibilidad, versión/hash y tamaño final. Probar instalación y actualización con datos existentes (QA22).
- [ ] Cerrar P0 y P1 del alcance acordado; ejecutar una regresión final sobre la misma RC firmada, incluyendo los dos dispositivos físicos; conservar matriz, evidencias, notas y requisitos reales. Si cambia código, nueva RC y regresión según impacto.
- [ ] Puerta: cero bloqueantes, 100% de QA acordado, firma/upgrade y licencia; publicar solo artefacto autorizado.

### M6 — Web de distribución (P1)
- [x] Existe base estática en `site/` (HTML y logo); no demuestra despliegue.
- [ ] QA21: desplegar sitio estático Render (sin backend de ASR), revisar HTTPS, móvil, instrucciones, requisitos, privacidad, versión, hash y enlace a APK firmada autorizada; no publicar descarga experimental como estable.
- [ ] Coordinar con M5: validar web antes de cierre global, habilitar descarga de producción solo con RC aprobada y licencias verificadas. Sin dependencia de Render durante la transcripción.

### P2 — Después de v1.0
Diccionario, idiomas adicionales, mejoras visuales no bloqueantes, formatos adicionales y otros motores. No comprometer estos cambios antes del cierre P0/P1.

## Orden y dependencias

1. M1.1 + pruebas de salidas existentes (M2), luego corregir P0 concretos encontrados; en paralelo recuperar corpus y referencias autorizadas.
2. M1.2–M1.4, QA06–10 y M3; cerrar problemas de calidad/durabilidad y mediciones físicas.
3. M4 sobre cola estable; preparar licencias y firma en paralelo sin distribuir todavía.
4. M5 y M6 coordinados; QA21 y QA22, regresión y publicación autorizada.

Sin fechas de entrega artificiales: la transición entre hitos depende de evidencias y puertas de salida.

## Principios
- Desde 2026-12-08, GitHub es la fuente de verdad y Linux Mint es el entorno local de referencia. Aplicar el [protocolo de continuidad y verificación](PROTOCOLO_CONTINUIDAD.md). Las rutas Windows documentadas son históricas o complementarias. Todo cambio versionable debe respaldarse y verificarse en GitHub; las evidencias y estados de QA existentes se conservan.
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
| M0 | P0 | Repositorio, fuentes reales, inventario y hashes de dependencias, baseline APK y QA | Clone limpio, CI básico verde, build completo local con assets verificadas; baseline sin cambios |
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
- Linux Mint + Bash, Android Studio, Kotlin/Gradle Wrapper, JDK17, SDK36, ADB como entorno local de referencia desde el 8 de diciembre. Windows/PowerShell y D:\CU quedan como entorno histórico/complementario. Compilar desde el directorio del proyecto y usar códigos de salida reales. Build local Mint pendiente de acreditar.
- GitHub: privado durante la preparación inicial; publicación del código por decisión explícita del propietario, previa revisión de información sensible e historial. La visibilidad no autoriza redistribución de modelos ni APK. Main estable y ramas por incidencia, commits pequeños, Issues con ID QA, PR y CI. No ONNX/APK/AAR/keystore/clases privadas/logcat en Git. Modelo y AAR con URL, revisión, SHA256 y licencia; hash de tokens ya verificado; licencias pendientes. GitHub Releases solo APK firmada si <2 GiB y si licencia permite redistribución; repo privado restringe descarga. No publicar claves ni archivos de estudiantes.
- GitHub Actions: Linux/JDK17 para Kotlin/lint/unidades sin pesos; workflow manual adicional para APK completa y Android API 35 x86_64 con traducción ARM64, ya validado con muestra sintética. Usar runner estándar, cuota confirmada, reserva de 20 GiB antes de build y 10 GiB antes de arranque; no activar costes sin autorización. La prueba física sigue siendo puerta separada. No repetir smoke aislado sin cambios relevantes.
- Python 3 + FFmpeg/ffprobe en Windows: corpus y hashes, WER, audio/formatos. JUnit para lógica; AndroidX Test/Espresso/UI Automator para flujos; adb/logcat/meminfo/batterystats para evidencia. UI Automator o Maestro opcional para selector del sistema. No duplicar herramientas con igual función.
- Dispositivos: Edge 40 8 GB ARM64; segundo Android ARM64 4 GB físico (con acceso autorizado), Android 8+ solo si se demuestra compatibilidad real. Emulador traducido sirve para pruebas funcionales compatibles; no certifica rendimiento físico. Firebase Test Lab opcional para pruebas cortas, cuotas vigentes; no subir grabaciones privadas. No depender de nube para uso de APK.
- Render: sitio estático desde site/ de main, autodeploy solo cambios aprobados; no ejecutar ASR. Revisar cuota y permisos. Sin costos adicionales deliberados; no habilitar facturación ni planes pagos sin aprobación.

## Control de alcance
1. Una ejecución por grupo de casos y versión. Si un caso falla, abrir issue con evidencia, modificar solo causa localizada, repetir ese caso y sus dependientes. No repetir pruebas verdes por rutina en cada parche.
2. Una sola ronda de ajuste inicial del pipeline y hasta una segunda si existe evidencia de P0; luego decisión: aprobar, declarar requisito no cumplido o investigar una causa específica. No rotar modelos por intuición. No declarar terminado si un P0 sigue fallando.
3. RC congelado: una regresión integral final sobre el mismo artefacto firmado, hash registrado. Si cambia código de producto, nueva RC y pruebas afectadas + puerta de regresión; no optimizaciones por métricas ya aprobadas.
4. Registro: ID de caso, commit, APK SHA, versión Android/dispositivo, modelo SHA, fuente audio SHA, duración audio real, total y tiempo inferencia, WER S/D/I, PSS muestreada, evidencia y PASS/FAIL/BLOCKED. No usar un archivo de otra ejecución como resultado nuevo.

## Bloqueantes actuales
- No hay acceso directo a D:\CU ni al ADB desde ChatGPT. La APK M0 exacta permanece local; la reconstrucción remota verificada es otro artefacto, no se requiere subir la original para avanzar.
- Referencia TXT y manifiesto de segmentos FLEURS localizados; el MP4 original no aparece en ruta esperada. Buscar en teléfono/Windows, verificar contra manifiesto anterior, reconstruir de WAV originales si no existe. No generar una nueva muestra aleatoria.
- Faltan corpus/clases reales con referencias autorizadas, segundo teléfono ARM64 de 4 GB y mediciones físicas. Falta verificar licencias y redistribución del modelo convertido, firma estable y tamaño final APK.
- Repositorio GitHub creado; existe base HTML estática. No se ha acreditado un servicio Render desplegado para este producto. No publicar demo como descarga estable antes de RC.

## Prioridad exclusiva M1 — 2026-12-11
Por instrucción de Giovanni, suspender desarrollo paralelo M2–M6 y P2 hasta completar la puerta M1 (QA01–QA05). Mantener candidatos existentes sin integrar ni duplicar. QA01 conserva aprobación numérica WER 2.895323%, 9S/2D/2I; no PASS formal. QA02–03 requieren clases argentinas autorizadas de 10–15 min con referencia humana y holdout independiente. QA04–05 requieren pruebas de silencio/ruido/cortes/repeticiones legítimas, Unicode y tokens desconocidos sobre Android real o traducido según matriz. PREC04: diagnóstico Android de PCM preparado, aún no ejecutado. PREC05: rama `feat/prec05-antialias-candidate` commit 86ff8845653391c60184d19b264ec3f3f795b8e4, FIR candidato verificado únicamente en host (50 comprobaciones de filtro + 11 de integración Kotlin; 61/61, sin ASR ni build Android). [Evidencia y reproducción](https://github.com/UsuarioComun94/conversor-de-clases/blob/86ff8845653391c60184d19b264ec3f3f795b8e4/qa/PREC05_ANTIALIAS.md). Mantiene recorrido de 16 kHz y política de segmentación; no altera main ni pesos. Siguiente: captura PCM Android y comparación A/B sobre tasas/canales variados, luego tareas PREC06–08 justificadas y cierre QA01–05. No convertir metas avanzadas en bloqueantes nuevos. PREC09/12 solo si procede; PREC10–11 de continuidad/regresión global mantienen dependencias posteriores. M2–M6 no se desarrollan mientras M1 esté abierto. No se acredita mejora WER ni rendimiento físico del FIR. No disparar CI sin cuota autorizada. Automatización anterior permanece desactivada.

## Política de implementación prioritaria — 2026-12-11
Por solicitud de Giovanni: reducir pruebas repetitivas y aumentar implementación para completar el roadmap. Objetivo operativo orientativo 80% implementación/integración, 20% validación/corrección, no métrica histórica ni reducción de criterios. M1 sigue primera puerta de integración y cierre; se permite adelantar código independiente P0 de M2/M3 en ramas separadas mientras se resuelven bloqueos de M1. No fusionar candidatos sin evidencia aplicable. Se reutiliza evidencia previa de código idéntico, agrupando CI Android por candidato y dependencias; una regresión completa al congelar el candidato o ante cambio material, no benchmark ASR por ajuste marginal. No perseguir meta avanzada WER 2% a costa de terminar v1.0; conservar WER obligatorio <=5%, límites de omisiones, integridad, privacidad y demás puertas. No relajar retroactivamente el rechazo 26s ni gates vigentes. No repetir smoke/PCM ya acreditados salvo impacto. QA01–22 conservan estados; pruebas físicas, recuperación, clases QA02/03 y firma siguen siendo indispensables. No P2 antes de P0/P1. No costes no autorizados.
Se creó rama `feat/m2-m3-delivery-candidate` commit 42c6f7d07e5f790deb563d8c8ee1d9eb23193a5b: port exacto de 15 blobs del candidato 88f38caf3faeef388cbc513675eff7e85c27534d sobre base actual sin conflictos, incluye siete archivos de producto, cuatro tests e informes. Correcciones nuevas: compatibilidad M4A en UI, confirmación persistente de recuperación y preservación de error timeout. Revisión estática y SHA remotos, sin compilación ni nueva ejecución. [Registro](https://github.com/UsuarioComun94/conversor-de-clases/blob/42c6f7d07e5f790deb563d8c8ee1d9eb23193a5b/qa/M2_M3_DELIVERY_CANDIDATE.md). Recuperación de último trabajo no equivale a cola multiarchivo; pendiente implementación y validación. Siguiente: resolver resultado adaptativo M1, congelar candidato; avanzar durabilidad/cola en rama sin cambiar motor, después importación/Drive y release conforme dependencias. No activar automatización anterior.

## Implementación prioritaria QA14 / QA17 — 2026-12-11
Candidata M2/M3 `feat/m2-m3-delivery-candidate`, HEAD 3996141a99040cd635aef3af394114f00b55b1a2. Tres commits nuevos: 6b8088343fbc2236180a83d022ecde920d175145 núcleo de cola persistente UUID/FIFO/estados/checksum/publicación atómica/resultados aislados; 91588f34d0bae0c45e2ee78baf6fa3c689809830 importador SAF de archivos y árbol con permisos persistentes y límites; 3996141a99040cd635aef3af394114f00b55b1a2 procesador de cola sincrónico usando motor, remux AAC/fallback compartido, hash de origen, journal, reproducción de límites de bloques y salidas por UUID. Una comprobación local compilada Kotlin/JVM de cola pasó; no se compiló Android ni se activó UI/servicio de cola. [Núcleo](https://github.com/UsuarioComun94/conversor-de-clases/blob/3996141a99040cd635aef3af394114f00b55b1a2/qa/QA14_PERSISTENT_QUEUE.md), [SAF](https://github.com/UsuarioComun94/conversor-de-clases/blob/3996141a99040cd635aef3af394114f00b55b1a2/qa/QA17_QUEUE_SAF.md), [procesador](https://github.com/UsuarioComun94/conversor-de-clases/blob/3996141a99040cd635aef3af394114f00b55b1a2/qa/QA14_QUEUE_WORKER.md). Próximo trabajo: conectar servicio foreground y lease exclusivo compartido con ruta anterior, pantalla de cola/selector múltiple/carpeta, resultado exportable por UUID, reconciliación de trabajo interrumpido y reintento explícito. La cola no está disponible para usuario final aún; QA14/17 sin PASS. Reutilizar esta implementación, no reescribirla ni repetir smoke; agrupar pruebas al congelar. M1 primera puerta de integración; rama principal sin cambios de producto; no costes ni publicación de binarios.

## QA14/17 — conexión de cola a la aplicación (2026-12-11, hora argentina)
Rama candidata `feat/m2-m3-delivery-candidate` HEAD 4bd7b3e1c2ab8d629e4be9413455b8132df1968d: integración de servicio foreground y pantalla de cola (d01c533f42cc57d0e57b847e3d31d2ffad47fc86), pausa recuperable y exportación parcial (HEAD). Selección múltiple/carpeta SAF, procesamiento FIFO, notificación, wake lock, progreso confirmado por bloque, historial individual, reconciliación de RUNNING interrumpido, reanudación journal, cancelación terminal y retry con UUID nuevo, exportación completa y parcial por UUID (parcial exige confirmación, sufijo y lease durante copia), exclusión intraproceso compartida con ruta antigua. Un harness JVM ejecutado con éxito, blobs exactos de cola/lease y harness verificados, ocho hilos contendientes, un titular, recuperación, reintento e integridad de archivos. [Documentación](https://github.com/UsuarioComun94/conversor-de-clases/blob/4bd7b3e1c2ab8d629e4be9413455b8132df1968d/qa/QA14_17_QUEUE_ANDROID.md). No se compiló Android ni ejecutó servicio/UI; no se acredita recuperación tras muerte real, PSS, autonomía, proveedor Drive, copia remota atómica ni QA14/17/20 formal. Drive vía SAF si proveedor autorizado disponible; enlaces directos QA18/19 aún no implementados. No se cambió motor ni se fusionaron productos en main. Próximo: revisar compilabilidad del candidato consolidado y plan agrupado de validación, implementar importación de enlaces autorizados (QA18/19), sin tocar credenciales, respetando límites de proveedor; mantener M1 como primera puerta. No CI nuevo.

## M4 — importación Drive y compilación M2/M3 (2026-12-12)
Run [48922958097](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/48922958097) SUCCESS sobre 4bd7b3e1c2ab8d629e4be9413455b8132df1968d: compileDebugKotlin/Lint/JUnit 43/43 sin errores ni omisiones, Lint 0 errores/32 advertencias, BUILD SUCCESSFUL 1m38s. Sin APK completa con pesos, emulador, UI runtime ni PASS formal. [Evidencia](../qa/evidence/M2_M3_COMPILE_48922958097.json).
QA18/19: candidata feat/m2-m3-delivery-candidate HEAD d6e115e38cd1d975fbbebc6d00cac86d7ba593c7, commits 06d086a4cbad118f5cd528e7c11e503258b50f7e y d6e115e38cd1d975fbbebc6d00cac86d7ba593c7. API Drive v3, enlace oficial validado, enumeración pública paginada, respeto canDownload/resourceKey, descarga local cancelable, tamaño/checksum/SHA256, dedup y proveedor privado para cola offline, UI con clave API restringida aportada por usuario en memoria (sin persistir ni incorporar al repo), HTTPS sin redirect y sin subir clases. Parser exacto ef3aa0e151f61836295774d21b81276a6396154c compilado Kotlin/JVM, 11/11 comprobaciones pasaron realmente. Resto de código nuevo pendiente de compilación y ejecución Android/Drive. [Documentación](https://github.com/UsuarioComun94/conversor-de-clases/blob/d6e115e38cd1d975fbbebc6d00cac86d7ba593c7/qa/QA18_19_DRIVE_IMPORT.md). Límites 8 GiB/archivo, 16 GiB/lote contabilizado conservadoramente, 1000 elementos; no bypass, claves o facturación no autorizadas, archivos privados vía SAF. Sin verificación real de cuota, enlaces ni proveedor, QA18/19/20 pendientes. Siguiente: bloque M5 licencias y firma de release, M6 preparación web; agrupar compilación del nuevo conjunto y resolver regresión M1 antes de integrar. No nuevas CI ni cambios de producto en main.

## 2026-12-13 — compilación integral y preparación M5/M6
[Run 49022897725](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/49022897725) SUCCESS sobre 02508b2c1777d3706355398a4874283911481e60. APK debug ARM64 986958622 bytes, SHA256 9c2146950bd4e118e18fe805e2707ec9fd978afc358f3b1c81116da7263f5621, 4/4 hashes de modelo, firma debug verificada, 49/49 JUnit, Lint 0 errores/44 advertencias, Gradle 143 s. Artefacto 16637268259 descargado; ZIP SHA256 y CRC y contenido build.json verificados en contenedor. [Evidencia](../qa/evidence/M1_M4_FULL_BUILD_49022897725.json). No se conserva APK original del runner ni se prueba runtime.
M5/M6: rama `feat/m5-release-preparation` HEAD 24a63d72c9c340f4c4ffc8fcc5aa6ea810501186, commits 837e51a161360a840c0c04969aff7d964add56e4 (versión RC explícita, firma privada local, verificación de certificado/ABI/SDK/hashes, LICENSE exacta sherpa-onnx y NOTICE) y 24a63d72c9c340f4c4ffc8fcc5aa6ea810501186 (preparación web, guía, privacidad, manifiesto de descarga bloqueado, guard de build actualizado). Host: bash -n, py_compile, hashes de los dos scripts exactos verificados; 8/8 manifest con ZIP sintético y herramientas Android simuladas; guard CI rechazó firma. Referencias internas de sitio y JSON revisados por lectura estática; sin despliegue ni prueba visual. [Firma](https://github.com/UsuarioComun94/conversor-de-clases/blob/24a63d72c9c340f4c4ffc8fcc5aa6ea810501186/docs/RELEASE_LOCAL.md), [Web](https://github.com/UsuarioComun94/conversor-de-clases/blob/24a63d72c9c340f4c4ffc8fcc5aa6ea810501186/docs/WEB_DISTRIBUCION.md), [Evidencia host](https://github.com/UsuarioComun94/conversor-de-clases/blob/24a63d72c9c340f4c4ffc8fcc5aa6ea810501186/qa/M5_HOST_CHECK_20261213.md). Código M5 no compilado aún, sin firma real, no se ha aprobado licencia de todos los binarios, ni autorización de titular. No se generaron claves ni se publicaron APK, pesos o release. No avanzar a publicación. Primera puerta de validación: regresión FLEURS del candidato M1–M4 compilado, manteniendo límites de <=13 errores y <=2 omisiones. QA02/03 clases reales, cola/formatos/Drive, hardware, firma, actualización y QA21/22 pendientes. No repetir build debug ya aprobado sin cambio. Nueva compilación será necesaria al congelar RC. No CI nueva iniciada.


## 2026-12-13 — continuidad y trazabilidad nativa M5
Rama `feat/m5-release-preparation` HEAD `b0cd26e585d15f0b90343c6781d2ec87335e4e2d`, verificada en remoto. Commits [f847793](https://github.com/UsuarioComun94/conversor-de-clases/commit/f84779322cfad6966402801c8679edb1a4bbebc2) y [b0cd26e](https://github.com/UsuarioComun94/conversor-de-clases/commit/b0cd26e585d15f0b90343c6781d2ec87335e4e2d): licencia MIT y avisos ONNX Runtime v1.27.1 exactos por blob, documentación de procedencia, manifiesto exige ambos avisos y script `scripts/audit_native.py` comprobado en host (py_compile, 5/5 casos sintéticos; blob `589e720c03cd5dcaea9b561a2baf57875c87f517`). API upstream confirma SHA256 del AAR fijado; versión ONNX Runtime 1.27.1 es el valor por defecto del script Android upstream, identidad de binarios reales pendiente; contenedor no tiene acceso de red para descargar AAR/ZIP. No se certifica la licencia completa. Guard de compilación anclado en f847793; descarga web y flags de aprobación siguen bloqueados. [Inventario](https://github.com/UsuarioComun94/conversor-de-clases/blob/b0cd26e585d15f0b90343c6781d2ec87335e4e2d/docs/LICENCIAS_RELEASE.md).
Siguiente puerta: ejecutar una sola regresión FLEURS del candidato M5/M6 actualizado usando el workflow manual `qa-fleurs-baseline.yml` sobre `feat/m5-release-preparation` (workflow activo ID 446208986), con confirmación de cuota por el titular. Esto compila la APK con nuevos avisos y aplica el guard de 13 errores/2 omisiones; no sustituye QA formal, RC firmada ni pruebas físicas. No se inició CI: el conector permite lectura y reintentos, no dispatch nuevo; cuota no verificada. Se conserva compilación anterior 49022897725 y matriz sin nuevos PASS. No se modifica producto en main ni se publica APK.


## 2026-12-14 — regresión numérica del candidato M5/M6 aprobada
[Run 49330521402](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/49330521402) SUCCESS, commit b0cd26e585d15f0b90343c6781d2ec87335e4e2d, rama feat/m5-release-preparation. 71 pruebas host, build debug 102 s, instalación y pipeline real DocumentsUI → MainActivity → M4A + TranscriptionService → TXT en Android API35 traducido. FLEURS fijo 449 palabras, 9S/2D/2I, WER 2.895323%, CER 1.257622%, 9 bloques, 0 tokens internos, no_regression=true; TXT SHA256 idéntico al run main 49159204368. QA01 conserva revisión humana pendiente; no se acredita certificación de cola/Drive, hardware ni RC firmada. Evidencia derivada del log y metadatos del artefacto (no descargado): [JSON](../qa/evidence/M1_REGRESSION_49330521402.json). No repetir FLEURS sin cambios relevantes; siguiente: pruebas funcionales pendientes y revisión de licencias, antes de firma/publicación. Sin nuevos PASS formales ni cambios de producto en main.


## 2026-12-14 — endurecimiento P0 sobre candidato FLEURS aprobado
Rama independiente [feat/p0-release-hardening](https://github.com/UsuarioComun94/conversor-de-clases/tree/dce9aaf681b78c5afebb803b7370a48b426e9a40), base b0cd26e585d15f0b90343c6781d2ec87335e4e2d (run 49330521402), HEAD dce9aaf681b78c5afebb803b7370a48b426e9a40. Commits 6e2f3a4 (coherencia de primera pista y exclusiones de backup Android), 29801e3 (limpieza segura de temporales de modelo), e9ac979 (pausa recuperable por presión de almacenamiento detectada y detención de cola), dce9aaf (guard y evidencia). 23/23 comprobaciones host JVM sobre tres blobs exactos. Nuevos JUnit preparados; compilación e integración Android pendientes. No se altera motor, pesos, decodificador de transcripción ni umbrales. [Detalle y límites](https://github.com/UsuarioComun94/conversor-de-clases/blob/dce9aaf681b78c5afebb803b7370a48b426e9a40/qa/P0_RELEASE_HARDENING_20261214.md). Priorizar ejecución agrupada QA08/09/14/15 y revisión de privacidad; no repetir FLEURS sin impacto. Sin nuevos PASS formales, sin merge de producto a main, sin CI iniciada ni publicación. Si falta espacio real para persistir la pausa, se conserva la recuperación de estado anterior; fallos nativos de escritura todavía requieren validación específica.


## 2026-12-14 — integridad de exportación y recuperación de audio
Rama [feat/p0-release-hardening](https://github.com/UsuarioComun94/conversor-de-clases/tree/5dc7a2d8e0e3698dfe379c155e07edc0fc89347a), HEAD 5dc7a2d8e0e3698dfe379c155e07edc0fc89347a. Cambios [bc97cd6](https://github.com/UsuarioComun94/conversor-de-clases/commit/bc97cd6c11fb852f4a1f481bee7f5fb83070f67a) (exportación SAF con verificación SHA256 y generación de permisos por resultado), [b4bd25f](https://github.com/UsuarioComun94/conversor-de-clases/commit/b4bd25f2bd25bddb0be54388226ba6061ee2346f) (checkpoint de M4A por hash, sin repetir extracción cuando coincide), [5dc7a2d](https://github.com/UsuarioComun94/conversor-de-clases/commit/5dc7a2d8e0e3698dfe379c155e07edc0fc89347a) (guard de build y gate de 57 JUnit). Nuevas comprobaciones JVM 27/27 (11 exportación, 6 generación, 10 checkpoint), acumulado 50/50 host de endurecimiento P0; no son PASS Android. [Registro](https://github.com/UsuarioComun94/conversor-de-clases/blob/5dc7a2d8e0e3698dfe379c155e07edc0fc89347a/qa/P0_RELEASE_HARDENING_20261214.md). Mantener Parakeet, decodificador y FLEURS congelados. Puerta siguiente: única compilación completa Android con android-ci.yml en esta rama y cuota confirmada; exigir 12 suites, >=57 JUnit sin fallos ni omisiones, Lint sin errores, APK debug firmada y hashes. Posteriormente pruebas dirigidas SAF/cola/audio/privacidad. No publicar ni fusionar todavía; no CI iniciada. No se acredita disponibilidad remota de SAF solo por releer el contenido, ni revocación de datos ya copiados por terceros.


## 2026-12-14 — compilación consolidada P0 aprobada (hora Argentina)
[Run 49442524910](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/49442524910) SUCCESS sobre 5dc7a2d8e0e3698dfe379c155e07edc0fc89347a, feat/p0-release-hardening. APK debug ARM64 987299132 bytes, SHA256 f2503d515bdbc0863f99049126253f5cd284f3212110b9cf8e5078b74dd90632, firma debug verificada, hashes 4/4 del modelo coincidentes con la referencia fijada, 57/57 JUnit en 12 suites, sin fallos, errores ni omisiones. Lint 0 errores/44 advertencias, Gradle 139 s. [Registro derivado del log y metadatos](https://github.com/UsuarioComun94/conversor-de-clases/blob/main/qa/evidence/P0_FULL_BUILD_49442524910.json); artefacto 16834397016 no descargado. Se acredita compilación y pruebas unitarias, no ejecución Android, SAF, privacidad de backups, recuperación real, Drive ni RC firmada. Próximo: preparar y ejecutar validación funcional dirigida QA08/09/14/15, sin repetir FLEURS por defecto. No se modificó producto ni matriz de QA formal, ni se inició CI nueva.
