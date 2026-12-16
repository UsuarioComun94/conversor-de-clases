# QA16 — captura física y evaluación de mediciones

Instrumental separado de producto. capture_physical.py obtiene por ADB USB, en modo solo lectura, modelo, API, ABI primaria, propiedades qemu/native bridge, MemTotal, SHA de APK QA instalada y muestras de dumpsys meminfo y settings de conectividad cada ~2 s. Rechaza emulador, traducción, APK no monolítica, directorio existente y conexión ADB TCP. Guarda trazas crudas y marca intervalos >5 s o resultados ambiguos como inválidos. No instala, borra ni activa/desactiva ninguna configuración. No requiere root. El sampler solo captura evidencia de laboratorio y debe mantenerse local: dumpsys puede incluir metadatos del dispositivo. No usar para clases privadas en CI.

Preparación posterior: dispositivo físico autorizado, APK debug correspondiente a candidato congelado, fixture pública/sintética de hash conocido, modo avión con WiFi y datos desactivados, USB ADB. Iniciar sampler y registrar por separado inicio real de procesamiento y fin visible, duración de audio por ffprobe, hash de TXT y M4A, validez de resultados y revisión de log de ANR/OOM. Recortar únicamente al intervalo acreditado de ejecución, normalizar tiempos a inicio real sin descartar muestras inválidas ni perder evidencia original. El evaluador no genera ni da por ciertos esos campos. No presentar la muestra anterior/posterior como tiempo de inferencia. Si falta una evidencia, no certificar. No confundir PSS muestreado con pico absoluto. Ajustes globales de conectividad no prueban ausencia de tráfico de todas las interfaces. No usar RTF de emulador como rendimiento físico.

Comandos de laboratorio (no se solicitan ahora):

```sh
python3 qa/local/capture_physical.py --serial USB_SERIAL --seconds 600 /ruta/privada/captura
python3 qa/local/physical_gate.py /ruta/privada/measurements.json
python3 -m unittest discover -s qa/local -p 'test_*physical*.py' -v
```

Contrato measurements.json: profile edge40 o arm64_4gb; device con qemu boolean, native_bridge, primary_abi, api entero, model, declared_ram_gib, mem_total_kib; apk_sha256, fixture_sha256, txt_sha256, m4a_sha256; completion_observed, output_verified, anr_count, oom_count, source_seconds, elapsed_seconds; samples con t_seconds, pss_kib, airplane/wifi/mobile_data booleanos. No distribuir un JSON sintético como evidencia real. Límites de matriz: Edge40 RTF total <=1 y PSS <=2.5 GiB; segundo dispositivo de 4 GB PSS <=1.8 GiB, sin ANR/OOM. RTF se informa para segundo equipo sin inventar umbral. Verifica coherencia de RAM/modelo, hash sintáctico, cobertura temporal <=5 s, estados y umbrales. QA16_MEASUREMENT_THRESHOLDS_PASS solo evalúa datos aportados; no constituye aprobación formal. Falta integrar captura y eventos de UI automáticamente, certificar autenticidad de datos y ejecución física. QA11 y QA22 siguen pendientes.

Pruebas host ejecutadas: 9 métodos unittest, 5 evaluador (incluye 8 rechazos como subtests) y 4 sampler (incluye casos ambiguos), todas aprobadas; py_compile OK. Blobs exactos a7ab650bc11b95755feea704762157b24ae298cb, ad1befc3eacfb4e9595893d92828ae98c09e1771, cef91817a6e430ef75be20660dbd532191d8736b, 6a7f34a02d1b717a3b509535fc15aff30e93fdbe. No se conectó un dispositivo ni se ejecutó ADB real: no disponible en contenedor. No cambiar matriz formal ni app.
