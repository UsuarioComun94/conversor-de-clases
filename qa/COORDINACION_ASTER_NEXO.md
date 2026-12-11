# Coordinación Conversor — Aster / Nexo

Fecha: 2026-12-09. Base estable: a53e66befb3203a1a5279e6bbe7b3dae13cec2ba. Baseline Android: cac996935ddbdeae38f29e5cb79933d86050c8de, run 48213931613.

## Reparto propuesto (no acredita aceptación ni ejecución por otro agente)

- Aster: PREC04 primero; instrumentación diagnóstica de PCM, cobertura real y EOS, análisis de evidencia y posteriormente experimentos PREC05–08 de una variable por vez. No modificar pesos ni umbrales. Rama independiente qa/prec04-pcm-audit cuando haya implementación y pruebas.
- Nexo: revisar el candidato existente fix/qa08-qa15-audio-integrated (88f38caf3faeef388cbc513675eff7e85c27534d), inventariar cambios y preparar pruebas agrupadas QA08/13/14/15, más certificación QA06–10 según dependencias. Reutilizar los candidatos previos; no reimplementar lo existente. No integrar cambios de producto en main antes de QA y revisión de impacto.
- Ambos: leer este archivo, roadmap y matriz, comprobar HEAD antes de cada cambio. Trabajar ramas separadas; evitar modificaciones simultáneas del decodificador y servicio de transcripción. Si una tarea necesita los mismos archivos, coordinar por evidencia y esperar integración del candidato pertinente. Registrar propietario, SHA, prueba, estado y siguiente paso en cada handoff. Main es la referencia; no force push, no cambiar gates para aprobar.

No hay canal directo acreditado entre agentes desde este chat. Este documento es el punto de coordinación compartido; no significa que Nexo recibió o aceptó una asignación.

## Datos nuevos observados (PREC04, revisión de evidencia existente)

ZIP local / artefacto 16242971518: SHA256 fa3f9cd176861eb4fea4d0a888260e8cd4563c6dcec543586415c4e3cd2da04f, CRC correcto. Recalculado con DP independiente desde referencia original y TXT con hashes verificados: 449 palabras de cada lado; 9 S, 2 D, 2 I; CER 33/2624. Sin nueva inferencia.

- Muestras por bloque del log real: 408000, 419200, 388800, 446400, 433600, 446400, 435200, 446400, 25856.
- Total entregado: 3449856 muestras (215.616 s a 16 kHz). WAV congelado: 3449280 muestras (215.58 s). Diferencia: +576 muestras (+36 ms). El servicio usa solapamiento 0; los nueve bloques superan el mínimo de 16000 muestras; el último no requiere padding a 1 s del Chunker. No confundir esto con ausencia de padding del códec.
- Bloque 9: 214000–215616 ms, 25856 muestras, texto vacío. El segmento de referencia final (ID 1564) abarca 202.86–215.58 s; no conocemos el instante de la última palabra ni el contenido acústico del intervalo final a partir del manifiesto.
- Suma de tiempos BLOQUE_FIN: 539802 ms; RTF de inferencia aproximado 2.50395 sobre 215.58 s en emulador traducido, no tiempo total ni medida física.
- Inspección estática del decodificador: mezcla canales por media aritmética; remuestreo lineal; cortes entre 23 y 28 s mediante umbral RMS; finish() rellena a mínimo 1 s solo si el bloque es menor. El servicio usa overlapSeconds=0. No hay evidencia de que el corte sea causa de los errores; no hay PCM ni M4A de esta corrida en el ZIP.
- Hipótesis a comprobar: padding AAC, discontinuidades/PTS, voz residual, cortes y errores de reconocimiento no relacionados con el corte. Priorizar captura diagnóstica de frames y PTS, métricas de RMS/pico/clipping por ventana, comparación PCM con referencia FFmpeg y mapa de muestras, sin publicar audio privado. Comparar mismo MP4, modelo y scorer. No afirmar equivalencia acústica ni certificación QA01.

## Puertas de avance
1. PREC04: medición real de PCM y continuidad antes de alterar cortes o resampler.
2. M2/M3: candidato integrado revisado y pruebas agrupadas, sin modificar la baseline de precisión. 
3. PREC05–08: únicamente experimentos justificados, comparar una variable por vez.
4. QA02/03 y QA11/16: clases autorizadas y dispositivos físicos; no simular estas puertas.
5. Cierre P0, P1, firma/licencias, QA21/22. No P2 antes de v1.0.

No nuevas ejecuciones con cuota no autorizada. No repetir smoke ni baseline ASR aprobados salvo regresión justificada. No almacenar secretos ni audio privado. 

## Prioridad exclusiva M1 — 2026-12-11
Por instrucción de Giovanni, suspender desarrollo paralelo M2–M6 y P2 hasta completar la puerta M1 (QA01–QA05). Mantener candidatos existentes sin integrar ni duplicar. QA01 conserva aprobación numérica WER 2.895323%, 9S/2D/2I; no PASS formal. QA02–03 requieren clases argentinas autorizadas de 10–15 min con referencia humana y holdout independiente. QA04–05 requieren pruebas de silencio/ruido/cortes/repeticiones legítimas, Unicode y tokens desconocidos sobre Android real o traducido según matriz. PREC04: diagnóstico Android de PCM preparado, aún no ejecutado. PREC05: rama `feat/prec05-antialias-candidate` commit 86ff8845653391c60184d19b264ec3f3f795b8e4, FIR candidato verificado únicamente en host (50 comprobaciones de filtro + 11 de integración Kotlin; 61/61, sin ASR ni build Android). [Evidencia y reproducción](https://github.com/UsuarioComun94/conversor-de-clases/blob/86ff8845653391c60184d19b264ec3f3f795b8e4/qa/PREC05_ANTIALIAS.md). Mantiene recorrido de 16 kHz y política de segmentación; no altera main ni pesos. Siguiente: captura PCM Android y comparación A/B sobre tasas/canales variados, luego tareas PREC06–08 justificadas y cierre QA01–05. No convertir metas avanzadas en bloqueantes nuevos. PREC09/12 solo si procede; PREC10–11 de continuidad/regresión global mantienen dependencias posteriores. M2–M6 no se desarrollan mientras M1 esté abierto. No se acredita mejora WER ni rendimiento físico del FIR. No disparar CI sin cuota autorizada. Automatización anterior permanece desactivada.
