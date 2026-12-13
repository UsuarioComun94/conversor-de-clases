# Inventario de licencias para la release (M5)

Se verificaron las declaraciones de prioridad de los componentes principales del baseline; **no es una autorización de publicación ni un inventario exhaustivo de binarios**.

| Componente | Declaración verificada | Evidencia primaria |
|---|---|---|
| Conversión PiterQ, fijada en `ee62c20c48abbd58972e9c7852acb04c30209d06` | CC BY 4.0 indicada por la ficha. Cambios upstream: exportación ONNX encoder/decoder/joiner y cuantización INT8. Conversión no oficial. | [README fijado](https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8/raw/ee62c20c48abbd58972e9c7852acb04c30209d06/README.md) · [metadatos](https://huggingface.co/api/models/PiterQ/parakeet-ultra-sherpa-onnx-int8/revision/ee62c20c48abbd58972e9c7852acb04c30209d06) |
| Moondream Parakeet Ultra original identificado por PiterQ en `73175eb7aeb0d82f1e2a6b53b3aabc10a90bcd0b` | CC BY 4.0 en los metadatos de esa revisión. | [metadatos fijados](https://huggingface.co/api/models/moondream/parakeet-ultra/revision/73175eb7aeb0d82f1e2a6b53b3aabc10a90bcd0b) |
| NVIDIA Parakeet TDT 0.6B v3 | CC BY 4.0 en la ficha consultada; su revisión exacta incorporada por el upstream no se deduce del HEAD actual. | [metadatos del modelo base](https://huggingface.co/api/models/nvidia/parakeet-tdt-0.6b-v3) |
| sherpa-onnx 1.13.6 | Apache-2.0 para el proyecto upstream. No demuestra por sí solo la cobertura de todos los binarios del AAR. | [LICENSE del tag v1.13.6](https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.6/LICENSE) |
| Código propio, logos y demás recursos de la app | No hay LICENSE raíz en el baseline. No inferir permiso de redistribución del código ni de las marcas. | Árbol base c9670c6. |

Conservar el `NOTICE.txt` ya empaquetado. Antes de liberar, incorporar las atribuciones con enlaces, la licencia CC BY y descripción de cambios de Moondream/NVIDIA/PiterQ; empaquetar el texto Apache-2.0 y los avisos aplicables, además de inspeccionar el AAR fijado, librerías nativas y APK final para inventariar y conservar sus avisos/licencias (incluidas las dependencias que finalmente estén empaquetadas). Documentar partes propias y marcas con el titular. No agregar el corpus ni los pesos a Git. No preparar firma de producción con claves de ejemplo ni subir APK/audios. La aprobación de release y redistribución queda abierta.

## Inspección del AAR fijado
Se comprobó el SHA256 `0012d9a28f15bd6fb966b62b70a75da3990512fdccce28b83098248ce4be1698` y se listó su contenido. Por ABI contiene `libonnxruntime.so`, `libsherpa-onnx-c-api.so`, `libsherpa-onnx-cxx-api.so` y `libsherpa-onnx-jni.so`. No aparecieron entradas cuyo nombre incluyera LICENSE/NOTICE en el AAR; esto no prueba ausencia de texto de licencia dentro de un binario. La configuración de producto solo empaqueta arm64-v8a. Para la entrega final, trazar versión y licencias de ONNX Runtime/vinculaciones adicionales y conservar textos y avisos en la APK firmada, sin suponer que el AAR ya los incorpora.

## M5 (2026-12-13)
Se empaqueta copia exacta de LICENSE sherpa-onnx v1.13.6 y se amplía atribución en NOTICE. Las fichas públicas actuales de PiterQ, Moondream y NVIDIA declaran CC BY 4.0; no se logró consultar por web la ficha PiterQ de la revisión fijada durante esta sesión. Se conserva evidencia previa sin presentarla como una nueva corroboración. Revisión de ONNX Runtime, avisos de dependencias nativas y titularidad del código/logo continúa pendiente. No se autoriza redistribución aún.
