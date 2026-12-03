# Dependencias fijadas (inventario de la base conocida)
No subir los modelos ni AAR al repositorio. Verificar las copias locales de D:\CU y la licencia de redistribución antes de release. El workflow inicial solo descarga AAR, no pesos.

- sherpa-onnx 1.13.6 AAR: https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.13.6/sherpa-onnx-1.13.6.aar ; SHA256 `0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698`.
- Conversión comunitaria de Parakeet Ultra: https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8/tree/ee62c20c48abbd58972e9c7852acb04c30209d06 ; revisión `ee62c20c48abbd58972e9c7852acb04c30209d06`.
- `encoder.int8.onnx`: 881596722 bytes, SHA256 `5f9e77e3bb2a540413815921b3bdb061e260ab33507cfe7723ada07a42e3fa82`.
- `decoder.int8.onnx`: 47233744 bytes, SHA256 `6459be92577be074cf99e6636232331561e15f9b4939fa0e0b3a30c3339d9a39`.
- `joiner.int8.onnx`: 25286331 bytes, SHA256 `3f043b74924f86c5826fe6d873207cc8bda4a95981ce9b8d2dad8032f701bcaf`.
- `tokens.txt`: SHA256 `d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d`, copia local contrastada byte a byte con la revisión fijada y verificada dentro de la APK en M0 (2026-12-02).

Fuentes de benchmark: FLEURS es-419, https://huggingface.co/datasets/google/fleurs (CC BY 4.0, verificar aviso de atribución antes de redistribuir). Grabaciones de clases reales: usar con consentimiento y no subir a GitHub/Render.
