# QA18/19 — importación pública Drive (candidata)

Implementación sobre 4bd7b3e1c2ab8d629e4be9413455b8132df1968d, cuya compilación Kotlin/Lint/JUnit pasó en run 48922958097 (43 tests, 0 errores Lint, 32 advertencias). No transferir esa aprobación a los cambios nuevos.

- API oficial v3: metadata files.get, files.list con parents y paginación, y files.get alt=media. Restricción a HTTPS y dominio oficial en los enlaces. La clave API estándar de Drive aportada por el usuario vive en memoria durante la importación, sin persistencia, sin incluirla en URL o código, sin OAuth ni cuentas de servicio. Se envía por encabezado X-Goog-Api-Key. Resource key cuando está disponible; sin bypass de restricciones, sin acknowledgeAbuse ni seguimiento de redirecciones. Permisos privados: selector SAF.
- Enumeración recursiva con dedup por ID, límite 1000 elementos, 100 páginas por carpeta, metadatos acotados. Rechaza atajos y documentos Workspace no multimedia. Comprueba canDownload, tamaño, espacio, checksum remoto disponible, SHA256 local y publicación atómica. Copias privadas direccionadas por SHA256, proveedor no exportado y lectura exclusivamente local; la cola deduplica por contenido y modo. Máximo 8 GiB por archivo y 16 GiB por lote de descargas contabilizadas; 64 MiB de reserva. No se borran copias confirmadas aunque falle enqueue; limpieza/gestión del almacenamiento pendiente. Las restricciones de proveedor pueden impedir descargas y listados incluso con enlace visible.
- Pantalla desde Cola de clases: selección del modo, enlace, clave API en campo protegido sin guardar estado, progreso, cancelación y alta de trabajos confirmados. No inicia ASR por sí sola. Al salir, cancela el trabajo de descarga; una lectura bloqueada puede tardar hasta timeout. Una descarga fallida no deshace otras ya encoladas. No se carga ni transfiere audio del usuario a un servidor. No se promete cuota ilimitada. INTERNET agregado para esta función; sin HTTP en claro; ASR y proveedor local no usan red.
- JUnit de parser incorporado, pendiente de ejecutar. Nueva integración revisada por lectura de código, sin compilación Android ni acceso real a Drive. QA18/19/20 formal pendientes. Para prueba real se necesita clave restringida, archivo/carpeta pública autorizados, caso denegado y modo avión tras descarga. No enviar la clave por chat ni subirla al repositorio. No se crea proyecto Cloud ni se activa facturación.

Referencias oficiales:
https://developers.google.com/workspace/drive/api/guides/search-files
https://developers.google.com/workspace/drive/api/guides/manage-downloads
https://developers.google.com/workspace/drive/api/guides/resource-keys
https://docs.cloud.google.com/docs/authentication/api-keys-best-practices

## Revisión posterior
Comprobación host real: Kotlin/JVM, OpenJDK 21, `DRIVE_LINK_HOST_PASS: 11/11`. Blob de DriveLink compilado coincide con remoto ef3aa0e151f61836295774d21b81276a6396154c. Harness `qa/local/DriveLinkHostCheck.kt`; ejecutar `kotlinc app/src/main/java/com/conversor/clases/DriveLink.kt qa/local/DriveLinkHostCheck.kt -include-runtime -d /tmp/drive-link.jar && java -jar /tmp/drive-link.jar`. JUnit Android aún no ejecutado. Verificación de descarga reforzada: el procesador compara hash del origen local con el SHA256 de su URI privada; reuse de caché solo si metadata incluye SHA256 y la copia local coincide; presupuesto de lote contabiliza intentos conservadoramente incluso si fallan o reutilizan caché; verificación de cancelación antes de encolar. Se deshabilita autofill de clave API. No se afirma validación de HTTP, proveedor Android ni compilación del nuevo conjunto. No se modifica el motor.


## Candidato de recuperación de descargas
Ver [QA15_19_ABANDONED_STAGES.md](QA15_19_ABANDONED_STAGES.md). Exclusión de importaciones simultáneas y limpieza de temporales abandonados, sin borrar descargas confirmadas. Host aprobado; Android pendiente.
