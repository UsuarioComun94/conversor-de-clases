# M5 — preparación de RC y firma local

Base integrada 02508b2c1777d3706355398a4874283911481e60: run 49022897725 aprobado (49/49, APK debug 986958622 bytes, SHA256 9c2146950bd4e118e18fe805e2707ec9fd978afc358f3b1c81116da7263f5621). No se reutiliza como aprobación de release ni se afirma compilación de cambios posteriores.

Se añade configuración de versión RC explícita (versionCode >2, versionName X.Y.Z-rcN), sin modificar los valores por defecto. El procedimiento privado Linux Mint usa dependencias locales con hashes congelados, checkout limpio, Gradle assembleRelease, zipalign y apksigner del SDK 36.0.0. La clave ya existente debe estar fuera del repositorio, con contraseña ingresada al firmador, nunca en código, CI ni argumentos. El titular debe elegir versión, alias, certificado esperado y custodiar/respaldar clave. No se genera una clave, firma ni publica nada automáticamente. El script requiere terminal interactiva, rechaza CI, genera directorio privado con umask 077 y no sube APK. Windows requiere adaptación o WSL; no se ha ejecutado firma real.

El manifiesto verifica certificado esperado, package de producción (sin sufijo .qa), versionCode/name, no debuggable, SDK, ARM64, hashes de cuatro assets y presencia de avisos; registra librerías nativas, tamaño, SHA256, commit y estado LOCAL_SIGNED_RC_NOT_APPROVED. No certifica toda la dependencia nativa ni reemplaza QA22 (upgrade con datos). Los campos de aprobación siempre false. No confundir manifest con autorización.

Uso posterior en entorno privado autorizado:
```bash
bash scripts/build-rc-local.sh /ruta/privada/release.jks ALIAS SHA256_CERTIFICADO VERSION_CODE VERSION_NAME
```
El fingerprint debe provenir de un certificado de confianza respaldado por el propietario. Nunca enviar contraseña o clave por chat. No ejecutar sin licencia y alcance autorizados; la validación QA se hará sobre una RC congelada. No instalar sobre una aplicación existente con firma distinta ni desinstalar sin respaldo.

Licencias: se incorpora copia exacta LICENSE sherpa-onnx v1.13.6 (blob d645695673349e3947e8e5ae42332d0ac3164cd7) y amplía NOTICE con atribución y cambios de modelo. Las fichas públicas actuales PiterQ, Moondream y NVIDIA confirman CC BY 4.0; el inventario previo documenta revisiones fijadas. En esta sesión la ficha de revisión exacta PiterQ no pudo abrirse; falta corroboración y revisión de avisos ONNX Runtime y demás bibliotecas, derechos de código y marca. Publicación bloqueada. Fuentes: https://huggingface.co/PiterQ/parakeet-ultra-sherpa-onnx-int8 ; https://huggingface.co/moondream/parakeet-ultra ; https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3 ; https://github.com/k2-fsa/sherpa-onnx/blob/v1.13.6/LICENSE .

Estado: implementado y versionado; sin compilación ni firma de esta revisión. M1–M4 ya compilados en base, pero no QA formal. No activar GitHub Releases hasta aprobación expresa del titular y QA01–22 y licencias.
