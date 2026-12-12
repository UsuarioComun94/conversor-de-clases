# Compilación integral M1–M4 — 2026-12-12

Producto congelado: 8b268e502af4a3576567d555377dcff9c6705949. Integra ambas candidatas sobre main 239487d9677d02333cf24e257035f550b7abc18f. Conflicto único de producto: TranscriptionService.kt; conserva journal, almacenamiento y lease de M2/M3, agrega renderizado M1 y evidencia debug. También aplica renderizado en QueuedJobProcessor. Cambia identificadores del pipeline para rechazar recuperación incompatible, preservando archivos anteriores; los registros de la candidata anterior no se migran automáticamente. El marcador [incierto] aislado no cuenta como voz reconocida en reanudaciones ni al completar.

Compilación manual por workflow existente android-ci.yml en esta rama, con confirmación de cuota. Descarga exactamente AAR y pesos fijados por hash, compila APK debug ARM64 completa, Lint y JUnit (al menos 49 pruebas, 8 suites), verifica assets empacados y firma debug. No arranca emulador ni repite FLEURS. Evidencia JSON y hashes, no publicación de APK/pesos. El script prepare-smoke conserva modos pipeline/smoke para pruebas posteriores y agrega compile. Congela todos los archivos de producto y pruebas antes del build. No se cambia main.

Estado: integración y configuración de CI preparadas; compilación integral pendiente de ejecución. No se garantiza runtime, WER, firma release, licencia de redistribución ni QA formal. No avanzar M5 hasta resolver build. El entorno local de ChatGPT no dispone de SDK Android ni acceso DNS directo a GitHub; el conector carece de despacho de workflow. Usuario puede iniciar con:
```powershell
gh workflow run android-ci.yml --repo UsuarioComun94/conversor-de-clases --ref feat/m1-m4-integrated-build -f quota_confirmed=true
```
