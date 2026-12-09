# Roadmap de precisión ASR — hacia v1.0

Fecha: 2026-12-08. Base inspeccionada: `4a43ea0140770fd2d74aa19141b78475dde0ae13`. Complementa [roadmap general](ROADMAP.md), [matriz QA](../qa/MATRIZ_QA.csv) y [protocolo de continuidad](PROTOCOLO_CONTINUIDAD.md). No modifica el producto ni sus puertas de aceptación. Por traducciones se entiende aquí transcripción de voz a texto en español; traducción entre idiomas no forma parte de este alcance.

## Objetivo y restricciones
Minimizar errores de reconocimiento sin sacrificar integridad, privacidad, estabilidad ni requisitos físicos. Mantener Parakeet Ultra INT8 + sherpa-onnx 1.13.6, CPU, Android ARM64 y ASR local. No activar servicios de pago ni descargar audio privado a CI público. No cambiar motor, cuantización o pesos salvo fallo P0 demostrado e irresoluble con pipeline, decisión documentada y autorización. No añadir diccionario de usuario u otras funciones P2 antes de cerrar P0/P1. Experimentos internos de léxico/decodificación solo si justifican una incidencia P0, y si la versión fijada admite el mecanismo.

## Diagnóstico real
- ParakeetOffline.kt: recognizer offline nemo_transducer, greedy_search, 2 hilos CPU, entrada 16 kHz; retorna texto recortado, no devuelve confianza ni timestamps por palabra. No asumir que el modelo o la API entregan puntuaciones calibradas o admiten hotwords/beam search.
- StreamingPcmDecoder.kt: PCM 16-bit/float, mezcla de canales, interpolación lineal de frecuencia, búsqueda de corte silencioso por RMS entre ~23 y 28 s con ventana 0.2 s y umbral relativo acotado; corte al máximo si no hay silencio. Relleno final hasta 1 s si es corto. Soporta solapamiento en Chunker.
- TranscriptionService.kt: solicita 28 s y overlapSeconds=0; decodifica, transcribe, concatena mediante ProcessingRules.appendSegment, guarda TXT parcial, registra límites de bloques y texto en QA debug (no timestamps de palabra). Lee extras vocabulary/fast_mode sin aplicarlos al reconocedor. No hay segunda pasada ni tratamiento explícito de incertidumbre en esta ruta.
- Hipótesis a probar, no defectos demostrados por métricas: aliasing en remuestreo descendente, pérdida de voz al mezclar canales, corte de palabras, errores en silencio, errores de vocabulario técnico, pérdida/duplicación al recuperar trabajos. No activar solapamiento sin una reconciliación comprobada; no eliminar repeticiones legítimas por coincidencia textual.
- [Smoke 47104877250](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47104877250): 3.52675 s de voz sintética, texto idéntico, 0% WER para esa frase, 19.469 s carga, 15.152 s inferencia. No acredita calidad real, pipeline multimedia ni rendimiento físico.
- Histórico Whisper (FLEURS, 449 palabras): 13 sustituciones, 3 omisiones, 4 inserciones, WER 4.45%; variante reconstruida 10.24%. No comparar hasta usar corpus, normalización y condiciones comunes. FLEURS original faltante; referencia y manifiesto existen según evidencia previa.

## Métricas y objetivos
WER = 100 * (S+D+I)/N; S sustituciones, D omisiones, I inserciones y N palabras de referencia. D/N e I/N se reportan separados; WER puede superar 100%. Micro-WER con suma de errores y palabras, macro por clase y desglose por condición (ruido, acento, término, corte). CER complementario, error de números/unidades, términos críticos exactos, frases completas omitidas, repeticiones artificiales, falsos positivos en silencio (caso sin referencia no tiene WER definido). Conservar texto bruto y normalizado, política fija de puntuación, mayúsculas, Unicode NFC, números y acentos; no ocultar errores semánticos por normalización. Registrar conteos enteros y referencias antes de medir. Reportar incertidumbre y tamaño de muestra; no elegir por diferencias triviales.

| Métrica | Puerta vigente | Meta avanzada propuesta |
|---|---|---|
| FLEURS WER | <=5% | <=2% |
| FLEURS omisiones | <=1%, máximo 4/449 | <=0.5%, máximo 2/449 |
| Clases argentinas WER | <=10% en cada clase | <=5% en cada clase |
| Clases argentinas omisiones | <=3% | <=1% |
| Duplicación artificial / tokens internos / pérdida de frases completas | 0 según QA aplicable | 0 |
| RTF total Edge 40 | <=1 | <=0.5 (ya objetivo no obligatorio) |
| PSS Edge 40 / ARM64 físico 4 GB | <=2.5 GiB / <=1.8 GiB y sin OOM | no aumentar sin justificación |
| Clase larga / archivo grande | 60–90 min / >1 GiB | preservar puerta |

Las metas avanzadas no sustituyen requisitos vigentes, no son promesas ni nuevos bloqueantes autorizados. Con 449 palabras, <=5% equivale a máximo 22 errores y <=2% a máximo 8 errores. No bajar criterios para pasar.

## Corpus y prevención de sobreajuste
- Recuperar los 20 WAV de FLEURS es-419 y orden exacto a partir del manifiesto/referencia; conservar hash de archivos, origen, licencia y parámetros de concatenación. Si solo se reconstruye el contenido, declarar que no es el MP4 original byte a byte. QA01 permanece BLOCKED hasta tener corpus comparable.
- Separar desarrollo (fixtures y clase técnica autorizada 10–15 min), validación durante ajuste (material adicional autorizado si disponible), holdout (segunda clase argentina 10–15 min, voces no usadas para ajustar). Una vez abierto el holdout final, no retocar con sus resultados sin nueva evaluación independiente. Documentar cualquier tamaño insuficiente o contaminación.
- Fixtures controlados: MP4 AAC, distintas tasas (16/44.1/48 kHz), canales, voz débil, ruido/reverberación, silencios, palabras que cruzan cortes, repeticiones reales, cifras/unidades, acentos y última sílaba. Referencias humanas revisadas para audio real; sintético para reproducibilidad y pruebas de borde, no para certificar exactitud general.
- En GitHub público solo referencias/fixtures no privados y con permiso de redistribución; para clases privadas conservar localmente hashes e informes agregados sin texto sensible. No publicar grabaciones, nombres de estudiantes, logs de segmentos privados ni APK/pesos.

## Fases y entregables
Todas las tareas siguientes están pendientes salvo las evidencias históricas arriba. IDs PREC no reemplazan QA01–QA22; son subtareas trazables.

| ID | Prioridad | Tarea | Aceptación / evidencia |
|---|---|---|---|
| PREC01 | P0 | M1.1: MP4 real por ruta de servicio y exportación | TXT y M4A correctos, PCM y segmentos comprobables; QA06–09 según alcance, sin sustituir UI por ASR directo |
| PREC02 | P0 | Evaluador reproducible Linux/Python: alineación S/D/I, WER, CER, omisiones e inserciones, desglose y hashes | Tests de inserción/omisión/sustitución/repetición/acento/vacío; política de normalización congelada; JSON/CSV de resultados |
| PREC03 | P0 | Corpus fijo y baseline Parakeet sin cambios | QA01 y clase de desarrollo QA02; misma entrada que comparaciones, medir por condición y documentar bloqueos |
| PREC04 | P0 | Auditoría de PCM/decodificación | Comparar duración, muestras, amplitud, tasas y canales contra referencia FFmpeg; detectar discontinuidades/EOS, aliasing, clipping y cancelaciones de fase |
| PREC05 | P0 | Experimentos de remuestreo y canales | Baseline lineal frente a filtro antialias/resampler de calidad y política de canales; preservar 16 kHz, muestras y voz; adoptar solo con evidencia y coste admisible |
| PREC06 | P0 | Segmentación y detección de voz | Comparar corte vigente con cortes por pausas y opciones VAD local compatibles; medir voz débil, ruido, silencio, final corto y frases cruzadas; no descartar voz solo por baja energía |
| PREC07 | P0 | Solapamiento y reconciliación | 0 s vs 1/2 s, respetar límite de entrada acreditado (si se añade contexto reducir bloque principal si procede); unión limitada al intervalo común, no dedup global, probar repeticiones legítimas y palabras cortadas |
| PREC08 | P0 | Tokens y texto fiable | Conservar salida bruta QA, convertir tokens internos en indicación explícita de incertidumbre, sin inventar correcciones; comprobar Unicode, números, unidades y términos técnicos. QA04–05 |
| PREC09 | P0 condicional | Decodificación/segunda pasada selectiva | Solo si baseline/pipeline no cumple y API/modelo fijados soportan alternativa: comparar greedy vs búsqueda alternativa, o redecodificar segmentos dudosos con contexto distinto; disparadores evaluados (no inventar confianza), resolución conservadora, medir errores y RTF/PSS |
| PREC10 | P0 | Continuidad de clase larga | Validar QA11–16, checkpoints por segmento con ID/rango/huella, reanudación sin huecos ni duplicados; comparar salida corrida continua frente a interrupción; medir RAM/RTF y almacenamiento |
| PREC11 | P0 | Evaluación final independiente | Congelar candidato, ejecutar QA01–05, QA11–16 pertinentes y holdout QA03; cumplir puertas originales, documentar metas avanzadas alcanzadas/no alcanzadas |
| PREC12 | P0 condicional | Decisión de motor | Si sigue fallando P0 tras rondas justificadas, informe comparativo con modelos offline compatibles y licencias, misma muestra y hardware; no sustituir motor automáticamente ni implementar P2 |
| PREC13 | P2 | Diccionario contextual de usuario y refinamiento avanzado | Solo tras cierre v1.0 o cambio de alcance autorizado; nunca reemplazar palabras por similitud sin control, medir falsos positivos en términos no presentes |

## Protocolo experimental
1. Baseline antes de modificar. Registrar commit, hashes de APK, modelo y audio, configuración, versión Android, entorno, duración, carga fría/caliente, RTF total e inferencia, PSS y S/D/I. Mantener referencia y scorer idénticos en comparaciones.
2. Una variable a la vez; comparar resultados emparejados por archivo. Validar sintéticos y clase de desarrollo, no optimizar para el holdout. Si se cambia normalización, recalcular baseline y candidato con la misma versión y documentar.
3. Priorizar reducción de omisiones, sustituciones de términos críticos e inserciones en silencio, además de WER. Rechazar mejora aparente que oculte pérdida de voz, introduzca duplicación o empeore puertas de rendimiento/estabilidad. Reportar delta WER en puntos porcentuales y diferencia relativa solo con denominador válido. Cuando haya suficientes unidades independientes, estimar intervalo de diferencia por bootstrap emparejado; si no, declarar incertidumbre.
4. Seleccionar el candidato que cumpla todos los P0 y minimice WER en corpus de desarrollo/validación, sin regresión relevante por condición; congelar antes del holdout. Conservar baseline y rollback. Una ronda inicial de ajuste y segunda solo con evidencia P0, como exige roadmap general; detener si el beneficio es marginal o no reproducible.
5. En emulador probar funcionalidad y calidad de salida; no certificar RTF ni PSS del Motorola con traducción x86. Pruebas de rendimiento finales en Edge 40 y ARM64 físico 4 GB. No habilitar facturación; agrupar pruebas para ahorrar recursos.
6. Respaldar cada cambio versionable en rama de GitHub, prueba y evidencia; usar Linux Mint/Bash. Registrar fallos, decisiones, commit y resultados. No subir pesos/clases privadas. Actualizar QA únicamente con evidencias suficientes.

## Orden inmediato
PREC01 → PREC02 y recuperación de corpus → PREC03 → PREC04–08 según errores observados → PREC09 si procede → PREC10–11 → decisión PREC12 solo si P0 sigue incumplido. Mantener M2–M6 del roadmap general; no retrasar recuperación/seguridad por perseguir décimas de WER. No repetir el smoke aprobado por rutina.

## Bloqueantes y estado
FLEURS MP4 original no localizado; existe reconstrucción documentada en rama previa, pero aún falta recuperar/verificar los archivos concretos desde Linux Mint o reconstruirlos con el manifiesto congelado. Referencias reales autorizadas y holdout pendientes; M1.1 sintético aprobado (ver actualización); no hay mediciones físicas completas. Acceso directo a Linux Mint/ADB no acreditado; workflows manuales requieren autorización cuando corresponda. Este documento es planificación verificada en Git, no implementación ni medición nueva. No se alteran estados QA ni criterios.

## Continuidad de trabajo — 2026-12-08
Se detectaron ramas previas no integradas. Se reutilizan los blobs de qa/m1-pipeline-corpus (473631703c644fe87fd4bb2ea91534d114e04a7d) de las herramientas locales (sin duplicar código) y el inventario preliminar de licencias. El commit previo documenta 7 pruebas host aprobadas y diagnóstico Linux FLEURS: 20 WAV reconstruidos, 449 palabras, MP4 215.58 s SHA256 2fefe385ea06e9e8785d0cf8793fb82373f84d2391008f9f449b4f4bd692a88c; 3.12% WER por WAV (9 S, 3 D, 2 I) y 2.45% por MP4/corte portado (8 S, 1 D, 2 I). Evidencia histórica de diagnóstico ASR reportada, no reejecutada en esta sesión; no es Android ni comparación byte a byte con el MP4 antiguo. No se dispone de esos archivos en este entorno. PREC01: gate existente y workflow manual preparado, 9/9 pruebas host; ejecución Android pendiente. PREC02: evaluador WER recuperado y ampliado con CER, tasas I/S/D y hash del scorer; 9/9 pruebas host aprobadas, desglose por condición y revisión humana pendientes. PREC03: diagnóstico auxiliar registrado, baseline Android pendiente. Los candidatos de producto QA08/14/15 (rama fix/qa08-qa15-audio-integrated, 88f38caf3faeef388cbc513675eff7e85c27534d) quedan preservados para revisión posterior; no mezclar baseline con cambios de producto antes de medir. No se cambia matriz formal ni se afirma aprobación nueva.

## Evidencia vigente — M1.1 aprobado (2026-12-08)
[Acta de QA](../qa/evidence/M11_48177516254.md) y [registro de hashes](../qa/evidence/M11_48177516254.json). PREC01: PASS de generación integrada local TXT/M4A en modo Ambos, 0% WER en 8 palabras sintéticas; exportación SAF, modos separados y otras puertas pendientes. PREC02: 18/18 host del commit ejecutado, no implica evaluación de corpus ni revisión humana. PREC03: herramienta de reconstrucción incorporada en e62041c, WAV auténticos aún pendientes. No modificar modelo antes de baseline Android. Matriz formal QA sin cambios; sin repetir prueba sintética aprobada salvo regresión.

## Actualización PREC03 — 2026-12-08
Reconstrucción desde FLEURS es_419 dev (20 WAV Float32 auténticos, archivo oficial verificado por usuario) completada en Linux Mint con a0e19a6. [Hashes y evidencia](../qa/evidence/PREC03_FLEURS_DEV_20261208.json). MP4 reconstruido diferente del histórico; candidato congelado para nueva línea base, pendiente cotejo binario independiente y prueba Android QA01. No se atribuye WER histórico a este archivo ni se cambia motor.

## Validación multimedia PREC03 — 2026-12-08
Usuario confirmó ambos SHA256 y decodificación FFmpeg completa sin errores. Audio 215.58 s, 16 kHz mono; WAV PCM16, MP4 AAC. [Evidencia](../qa/evidence/PREC03_FLEURS_DEV_20261208.json). Corpus listo como entrada congelada; QA01 pendiente. Se preparó recuperador de referencias desde TSV oficial con prueba local simulada y exigencia de hashes originales; pendiente TSV oficial y gate Android de precisión. No se afirma todavía WER ni equivalencia con reconstrucción histórica.

## Referencias FLEURS recuperables y benchmark Android candidato
El usuario confirmó REFERENCE_MATCH y cmp exacto con dev.tsv oficial. Se prepara workflow independiente `qa-fleurs-baseline.yml` con bloqueo ante cualquier SHA distinto del corpus congelado antes de compilar. PREC03: corpus listo, benchmark remoto candidato pendiente de prueba; conserva aceptación WER <=5%, D<=4/449 y revisión humana. No comparar WER histórico como medición de la misma entrada. No se modifica motor ni se autoriza un nuevo coste.

## Resultado del primer benchmark remoto PREC03
25/25 pruebas host aprobadas, 20 WAV y referencia/PCM idénticos a Mint. Run 48202312490 detenido por diferencia de MP4 antes de compilar. Se preserva variante Mint y se congela la variante CI observada antes del primer ASR como nuevo candidato remoto; se exige SHA exacto, sin cambiar umbrales. No hay WER Android real ni PASS QA01. Repetibilidad de la variante CI pendiente.

## PREC03 — baseline Android medido (2026-12-08 AR / 2026-12-09 UTC)
[Run 48213931613](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/48213931613) SUCCESS, job 147996830926, commit cac996935ddbdeae38f29e5cb79933d86050c8de. Variante CI reproducida exactamente y gate de corpus aprobado; APK compilada e instalada, Android API35 x86_64 con traducción ARM64, ruta DocumentsUI → MainActivity → M4A + TranscriptionService → TXT. Resultado real QA01: 449 palabras, S=9 D=2 I=2, WER 2.895323%, CER 1.257622% (33/2624), tokens internos visibles=0. Umbrales numéricos aprobados; revisión humana pendiente, no PASS formal. 9 bloques contiguos 0–215616 ms, último vacío (214000–215616); no prueba ausencia de voz en ese intervalo. Duración fuente 215.58 s, salida 215.616 s, delta +36 ms; no demuestra conservación de muestras ni ausencia de distorsión. ZIP de evidencia descargado, SHA256 fa3f9cd176861eb4fea4d0a888260e8cd4563c6dcec543586415c4e3cd2da04f y CRC comprobados, TXT y JSONL coinciden con hashes reportados. APK d7044eefb34a70236b86c4f0f097e97778e200b74303a5449031c58d9d6567e1; entrada 5b058349f59087f3643ab79215858944003bd7866c7c733281f4aa4795f963a3; referencia 835fb93a4f75e79c45f7b988ca7b33b2b7f0a8eb91e1d275663117e810215f95; scorer 1f25c7ae3c9c3b30558621734e1f9123e65754b7edba7964e4a069549b18c241. [Artefacto temporal](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/48213931613/artifacts/16242971518). Sin referencia textual ni audio en ZIP: no recalculado WER independientemente ni revisada continuidad semántica. No certificar rendimiento físico. No modificar motor. PREC04: auditar PCM antes de ajustar parámetros; medir muestras por bloque, cobertura, clipping, RMS y silencio final con fixture congelada; distinguir padding AAC de pérdida real. Comparaciones PREC05–08 emparejadas con mismo corpus, scorer y modelo, una variable por vez; no optimizar sin evidencia de causa.
