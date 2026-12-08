# PREC01–PREC03 — Continuidad de QA

Base estable: f2b81218dc8405053500c461adaa2523fe185b80. Se recuperan exactamente los scripts de la rama qa/m1-pipeline-corpus (473631703c644fe87fd4bb2ea91534d114e04a7d); sus pruebas host históricas no se presentan como ejecuciones de este commit.

## Ejecución remota
El workflow manual qa-precision-integrada.yml reutiliza las reservas de disco y el AVD API35 del smoke aprobado. Mantiene la verificación de pesos, el APK del producto baseline y genera un MP4 sintético AAC estéreo 44.1 kHz. Instala solo el APK principal; usa la actividad real, DocumentsUI y permisos persistentes, no invoca directamente el reconocedor. Verifica TXT, audio AAC reproducible, continuidad de los bloques y hash de APK. No acredita exportación/compartir SAF ni QA01–QA22 completos. El verificador sintético normaliza acentos; no sustituye el scorer de benchmark que conserva diacríticos. El generador y verificador host se ejecutan primero. Solo evidencia sintética en artefacto de retención 3 días; sin pesos ni APK.

Se reutiliza prepare-smoke.sh sin modificarlo: compila también APK instrumental pero no la instala ni ejecuta; costo menor de compilación adicional a eliminar en una mejora posterior. La automatización del selector DocumentsUI todavía no fue ejecutada en este entorno, puede necesitar ajustes. Si falla, conservar evidencia y resolver causa, sin bypass de la interfaz ni cambio de umbral. El workflow es manual, cuota confirmada, máximo 30 min. No se lanzó en esta sesión.

Desde Linux Mint, con gh autenticado:
```bash
gh workflow run qa-precision-integrada.yml --repo UsuarioComun94/conversor-de-clases --ref qa/precision-integrada -f quota_confirmed=true
```
Nota: GitHub exige que un workflow con workflow_dispatch exista también en la rama predeterminada antes de activarlo desde una rama. No lanzar hasta comprobar registro o integrar exclusivamente la definición QA revisada. Alternativamente ejecutar el gate local según qa/local/README.md en un emulador nuevo autorizado. No operar un teléfono personal.

## Corpus
La rama previa documenta reconstrucción y benchmark Linux, no conserva los binarios en Git. Recuperar archivos locales o reconstrucción verificable a partir de manifiesto y WAV, luego medir en Android sin tocar parámetros de reconocimiento. No subir material privado.
