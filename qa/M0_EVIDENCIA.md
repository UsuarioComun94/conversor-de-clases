# M0 — Registro de evidencia y bloqueo de compilación completa

## CI comprobado
- Ejecución: https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47002469028
- Commit probado: `ec2c3474511ce2508f04716f8ef486ef2ab51967`.
- Job smoke: éxito. AAR fijado y SHA256 validado; Kotlin compilado; Lint: 0 errores, 22 advertencias.
- JUnit: ChunkerTest 5/5, ProcessingRulesTest 12/12; 0 fallos, errores u omisiones. Son pruebas unitarias, no QA01–QA22 completos.
- Comparación con `d878bb4f4283d08c46199c36ffacae6a104a1dbc`: único cambio posterior en código/archivos fue el docstring raw del verificador Windows; sin cambios Android. El repositorio se encuentra privado.
- Advertencias de Lint: target SDK, versión Gradle, ABI ChromeOS, iconos y localización de textos. No son bloqueos del smoke; no se modifican dependencias ni alcance por ellas.

## Puerta M0 todavía abierta
El CI no contiene los pesos del modelo ni acredita una APK completa. Usar `qa/verificar_build_limpio.py` desde Windows con las dependencias originales en D:\CU y un destino nuevo. No modificar el original, instalar, desinstalar ni publicar APK durante esta comprobación. El verificador contrastará tokens con la revisión remota, hashes de los pesos/AAR y assets dentro de la APK. Conservar `m0_resultado.json` y `compilacion_limpia.log`.

No se ha ejecutado el verificador en Windows ni confirmado la equivalencia con la baseline local. No marcar M0 aprobado hasta recibir evidencia. No modificar motor ni umbrales.

## Observaciones para pruebas posteriores
- El código copia los pesos del APK a almacenamiento interno: medir el espacio total real y el pico de primera ejecución en QA15/QA16. Los tres ONNX suman 954116797 bytes; no confundir el tamaño de pesos con el del APK ni con el almacenamiento instalado.
- El manifiesto actual no declara INTERNET: el motor local no depende de red; los flujos de descarga Drive de M4 siguen pendientes de validación y no se presentan como operativos.
- Licencia de redistribución y hash fijo de tokens siguen pendientes según inventario.
