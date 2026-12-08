# PREC01–PREC03 — Continuidad de QA

Base estable: f2b81218dc8405053500c461adaa2523fe185b80. Se recuperan exactamente los scripts de la rama qa/m1-pipeline-corpus (473631703c644fe87fd4bb2ea91534d114e04a7d); sus pruebas host históricas no se presentan como ejecuciones de este commit.

## Ejecución remota
El workflow manual qa-precision-integrada.yml reutiliza las reservas de disco y el AVD API35 del smoke aprobado. Mantiene la verificación de pesos, el APK del producto baseline y genera un MP4 sintético AAC estéreo 44.1 kHz. Instala solo el APK principal; usa la actividad real, DocumentsUI y permisos persistentes, no invoca directamente el reconocedor. Verifica TXT, audio AAC reproducible, continuidad de los bloques y hash de APK. No acredita exportación/compartir SAF ni QA01–QA22 completos. El verificador sintético normaliza acentos; no sustituye el scorer de benchmark que conserva diacríticos. El generador y verificador host se ejecutan primero. Solo evidencia sintética en artefacto de retención 3 días; sin pesos ni APK.

prepare-smoke.sh admite modo pipeline que compila solamente el APK principal; el modo smoke original queda como valor por defecto. La automatización del selector DocumentsUI todavía no fue ejecutada en este entorno, puede necesitar ajustes. Si falla, conservar evidencia y resolver causa, sin bypass de la interfaz ni cambio de umbral. El workflow es manual, cuota confirmada, máximo 30 min. No se lanzó en esta sesión.

Desde Linux Mint, con gh autenticado:
```bash
gh workflow run qa-precision-integrada.yml --repo UsuarioComun94/conversor-de-clases --ref main -f quota_confirmed=true
```
Activar solo después de comprobar el commit remoto y cuota disponible. La definición y los scripts son QA, no cambios del producto. Alternativamente ejecutar el gate local según qa/local/README.md en un emulador nuevo autorizado. No operar un teléfono personal.

## Corpus
La rama previa documenta reconstrucción y benchmark Linux, no conserva los binarios en Git. Recuperar archivos locales o reconstrucción verificable a partir de manifiesto y WAV, luego medir en Android sin tocar parámetros de reconocimiento. No subir material privado.

## Verificación host de esta sesión
Se reprodujeron los tres archivos originales con hashes Git idénticos (51364d7e, 416d9a88 y bd38f77b). Python 3.13.5 y FFmpeg 7.1.5 en Linux: 7/7 en 2.019 s. Después se agregó CER exacto, tasas de inserción/sustitución y huella del scorer; se corrigió la etiqueta seleccionada «✓ Ambos» y se agregó desplazamiento limitado y captura de UI. Segunda ejecución: 9/9 en 1.868 s; 14641 comparaciones exhaustivas de distancia de caracteres contra el DP original. Blobs probados: benchmark.py 004b167c83bb46569d4b7fb10e613feb5489408d, media_gate.py f3758dfa9617ad018c708f07c510d0b67cc62be7, test_conversor.py 9103b0622f5fe4ff574450f5c327f3af1ea3a083. Estas pruebas host no ejecutan ADB ni Android. El workflow integrado todavía pendiente. No repetir smoke aislado. No cambiar umbrales ni estado formal QA.

## Incidencia PREC01 — 48169045291 (2026-12-08)
- [Run fallido](https://github.com/UsuarioComun94/conversor-de-clases/actions/runs/48169045291), commit bae21805337c6b249cfd8652bea097a07383f10c, job 147841710471. Pasaron host, compilación, arranque API35, instalación y generación MP4 (SHA256 4e63e6d41ef5a428f845e86e35bddb786e066c6c0f980ec300abbe321cf603fa). Falló antes del reconocimiento al exigir permiso persistente. Se descargó e inspeccionó ZIP 16221927659, SHA256 357da18b774f28d9e1fcdd99d0d5414be86f359b77c1c88dd6a0248265bf1331, con last-ui.xml: MainActivity mostraba «✓  Conversor_QA_M11.mp4» y «✓ Ambos». No se guardó el volcado original de permisos; no se puede afirmar si Android denegó el permiso o si el comando/parseo falló.
- Corrección: usar `dumpsys activity permissions`, ruta explícita de [ActivityManagerService Android 15](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android15-release/services/core/java/com/android/server/am/ActivityManagerService.java), con registro antes/después y espera acotada; parsear registros separados y exigir bit de lectura persistida, paquete exacto, un permiso nuevo en instalación limpia. Confirmar selección en MainActivity, no coincidencia en DocumentsUI, y SHA de MP4 remoto. Guardar evidencia y log en fallo. Sin conceder artificialmente permisos, modificar APK ni bajar requisitos. El motor no fue ejecutado en el run fallido.
- Host: cinco tests nuevos ejecutados (5/5) en Python 3.13.5; el parser de selección también confirmó el XML real del run. Blobs comprobados localmente: uri_gate.py ab1bb395c0786bb8fdb5f136413e02d5e25232e3 y test_uri_gate.py 09b270a8894b93caf06de7369e93bef9e387de3f. No se repitieron las 9 pruebas anteriores en esta sesión; siguiente workflow ejecutará el conjunto completo. La integración con ADB y el permiso real siguen pendientes. No certificar PREC01 ni QA14.
