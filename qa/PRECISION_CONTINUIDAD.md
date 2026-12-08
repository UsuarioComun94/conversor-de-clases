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
