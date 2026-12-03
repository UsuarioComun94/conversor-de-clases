# M0 — Registro de evidencia de compilación limpia

## CI comprobado
- Ejecución: https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/47002469028
- Commit probado: `ec2c3474511ce2508f04716f8ef486ef2ab51967`.
- Job smoke: éxito. AAR fijado y SHA256 validado; Kotlin compilado; Lint: 0 errores, 22 advertencias.
- JUnit: ChunkerTest 5/5, ProcessingRulesTest 12/12; 0 fallos, errores u omisiones. Son pruebas unitarias, no QA01–QA22 completos.
- Comparación con `d878bb4f4283d08c46199c36ffacae6a104a1dbc`: único cambio posterior en código/archivos fue el docstring raw del verificador Windows; sin cambios Android. El repositorio se encuentra privado.
- Advertencias de Lint: target SDK, versión Gradle, ABI ChromeOS, iconos y localización de textos. No son bloqueos del smoke; no se modifican dependencias ni alcance por ellas.

## Compilación completa desde clon limpio — aprobada
El CI no contiene los pesos del modelo ni acredita una APK completa. Usar `qa/verificar_build_limpio.py` desde Windows con las dependencias originales en D:\CU y un destino nuevo. No modificar el original, instalar, desinstalar ni publicar APK durante esta comprobación. El verificador contrastará tokens con la revisión remota, hashes de los pesos/AAR y assets dentro de la APK. Conservar `m0_resultado.json` y `compilacion_limpia.log`.

Resultado reportado por el usuario desde Windows (2026-12-02, Argentina): `BUILD_VERIFIED`, código de salida 0. Commit compilado `e2641a3f55df04dc117e5ed8c32c447b5c51f600`. APK debug QA: 986860114 bytes; SHA256 `fb75f68f360a46612f7ad132da17c4c83421770c314a484c98cdec216896a4a9`. Modelo revisión `ee62c20c48abbd58972e9c7852acb04c30209d06`; tres ONNX, AAR y tokens verificados. SHA256 de tokens `d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d`. El verificador contrastó los pesos y tokens dentro del APK. Informe y APK permanecen en el clon local `D:\CC-Clean-20261202-225822`; no se suben binarios. La primera ejecución se interrumpió alrededor de la clonación al canalizar stderr en PowerShell; la segunda con Start-Process y redirecciones separadas finalizó correctamente. No se exige repetir la compilación. La evidencia acredita compilación desde clon, no igualdad binaria con APK anterior ni rendimiento físico. Baseline anterior y pruebas funcionales quedan separadas.

## Observaciones para pruebas posteriores
- El código copia los pesos del APK a almacenamiento interno: medir el espacio total real y el pico de primera ejecución en QA15/QA16. Los tres ONNX suman 954116797 bytes; no confundir el tamaño de pesos con el del APK ni con el almacenamiento instalado.
- El manifiesto actual no declara INTERNET: el motor local no depende de red; los flujos de descarga Drive de M4 siguen pendientes de validación y no se presentan como operativos.
- Licencia de redistribución sigue pendiente; hash de tokens capturado y contrastado con revisión fijada.
