# Protocolo de continuidad y verificación

Vigente desde el 8 de diciembre de 2026. El repositorio GitHub es la fuente de verdad del proyecto. El entorno de trabajo del propietario es Linux Mint; Windows es un entorno histórico o complementario, no un requisito para continuar.

## Reglas operativas
1. Antes de cambiar código, consultar la rama main, el roadmap, la matriz QA y las últimas evidencias. Identificar el commit de partida y los criterios de aceptación.
2. Todo cambio de código, scripts de compilación/pruebas, configuración versionable, documentación y corrección debe quedar respaldado en GitHub mediante commits identificables. No dejar trabajo útil únicamente en una sesión, archivo temporal o equipo local.
3. Usar ramas por incidencia para cambios de producto; preservar main como base estable. Hacer commits acotados; verificar el diff y el SHA remoto. Integrar mediante revisión y pruebas correspondientes, sin forzar ramas ni reescribir historial. Un candidato pendiente de pruebas puede quedar respaldado en su rama sin declararlo estable. Los cambios exclusivamente documentales pueden incorporarse directamente si se verifica el alcance.
4. Priorizar P0, después P1 y finalmente P2. Siguiente tarea: M1.1, flujo multimedia completo. Mantener el motor y los umbrales congelados salvo fallo P0 fundamentado. No repetir pruebas aprobadas sin cambios relevantes, excepto regresión final acordada.
5. Antes de cerrar cada tarea, ejecutar comprobaciones proporcionadas a su alcance: sintaxis, compilación, pruebas unitarias, instrumentación o prueba física cuando corresponda. Guardar evidencia reproducible y distinguir revisión estática de ejecución real. Un commit exitoso no acredita el funcionamiento del código.
6. Registrar en roadmap/matriz o informe QA la tarea, cambios, criterios, commit probado, entorno, comandos, resultados, limitaciones y enlaces a runs. Para artefactos relevantes registrar SHA256, versión, tamaño y origen. Mantener estados separados: diseñado, implementado, parcialmente probado, verificado, fallido o bloqueado. No marcar PASS sin evidencia suficiente.
7. Usar Linux Mint/Bash, Gradle Wrapper y JDK 17 para instrucciones de continuidad; evitar dependencias de rutas D:\\ o herramientas exclusivamente Windows. Mantener las instrucciones históricas de M0 y las evidencias originales. Validar las nuevas instrucciones antes de presentarlas como comprobadas.
8. GitHub Actions: aprovechar la infraestructura remota verificada; no iniciar ejecuciones con costes no autorizados. Los workflows manuales conservan confirmación de cuota cuando aplique. No duplicar pruebas ni introducir servicios nuevos sin justificación.
9. El repositorio es público: no subir credenciales, claves de firma, tokens de acceso, datos personales, clases privadas, logs sin sanear, pesos ONNX/AAR/APK o binarios cuya redistribución no esté autorizada. Los datos y binarios excluidos se respaldan fuera del repositorio público en almacenamiento privado autorizado; en Git se conserva el inventario, hashes y procedimiento de recuperación. No afirmar que existe un respaldo externo si no se comprobó.
10. Al cerrar una tarea, verificar que los archivos y commits estén efectivamente disponibles en GitHub, registrar qué pruebas se ejecutaron y cuáles faltan, y proporcionar el enlace al commit o rama y a la evidencia. No confundir un push con una copia de seguridad independiente.

## Criterio de cierre
- Cambios versionados y comprobados contra el remoto.
- Evidencia de pruebas aplicables y criterios conservados.
- Roadmap y matriz QA actualizados cuando cambia el estado.
- Sin secretos, datos privados ni binarios no autorizados.
- Pendientes y bloqueos explícitos; no presentar candidatos como release estable.

## Continuidad desde Linux Mint
Para obtener el código público:
```bash
git clone https://github.com/UsuarioComun94/conversor-de-clases.git
cd conversor-de-clases
git status --short --branch
git rev-parse HEAD
```
Para una copia ya existente, revisar cambios locales antes de actualizar:
```bash
git status --short --branch
git fetch origin
git pull --ff-only
git rev-parse HEAD
```
No ejecutar pull si existen cambios locales sin revisar. Estos comandos recuperan fuentes versionadas; no recuperan automáticamente pesos, APK, claves ni corpus excluidos. Consultar [dependencias](DEPENDENCIAS.md), [roadmap](ROADMAP.md), [matriz QA](../qa/MATRIZ_QA.csv) y [evidencias remotas](../qa/PLAN_QA_REMOTO.md). La compilación local en Mint todavía no está acreditada; no confundirla con el build Windows o el smoke Linux de GitHub.

## Política de implementación prioritaria — 2026-12-11
Por solicitud de Giovanni: reducir pruebas repetitivas y aumentar implementación para completar el roadmap. Objetivo operativo orientativo 80% implementación/integración, 20% validación/corrección, no métrica histórica ni reducción de criterios. M1 sigue primera puerta de integración y cierre; se permite adelantar código independiente P0 de M2/M3 en ramas separadas mientras se resuelven bloqueos de M1. No fusionar candidatos sin evidencia aplicable. Se reutiliza evidencia previa de código idéntico, agrupando CI Android por candidato y dependencias; una regresión completa al congelar el candidato o ante cambio material, no benchmark ASR por ajuste marginal. No perseguir meta avanzada WER 2% a costa de terminar v1.0; conservar WER obligatorio <=5%, límites de omisiones, integridad, privacidad y demás puertas. No relajar retroactivamente el rechazo 26s ni gates vigentes. No repetir smoke/PCM ya acreditados salvo impacto. QA01–22 conservan estados; pruebas físicas, recuperación, clases QA02/03 y firma siguen siendo indispensables. No P2 antes de P0/P1. No costes no autorizados.
Se creó rama `feat/m2-m3-delivery-candidate` commit 42c6f7d07e5f790deb563d8c8ee1d9eb23193a5b: port exacto de 15 blobs del candidato 88f38caf3faeef388cbc513675eff7e85c27534d sobre base actual sin conflictos, incluye siete archivos de producto, cuatro tests e informes. Correcciones nuevas: compatibilidad M4A en UI, confirmación persistente de recuperación y preservación de error timeout. Revisión estática y SHA remotos, sin compilación ni nueva ejecución. [Registro](https://github.com/UsuarioComun94/conversor-de-clases/blob/42c6f7d07e5f790deb563d8c8ee1d9eb23193a5b/qa/M2_M3_DELIVERY_CANDIDATE.md). Recuperación de último trabajo no equivale a cola multiarchivo; pendiente implementación y validación. Siguiente: resolver resultado adaptativo M1, congelar candidato; avanzar durabilidad/cola en rama sin cambiar motor, después importación/Drive y release conforme dependencias. No activar automatización anterior.
