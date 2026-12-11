# PREC08 / QA05 — política de incertidumbre

Candidato independiente sobre 5080a07a3e3904fda49a06c3e702ca4f5fc5061b; no integrado en main. Tokens explícitos conocidos (<unk>, <unknown>, <blank>, <blk>, <pad>, <eps>, <s>, </s>, [unk], [unknown]) y caracteres de reemplazo/NUL se muestran como [incierto]. No sustituir por palabras inferidas, no eliminar repeticiones, no corregir números/tildes ni eliminar etiquetas desconocidas a ciegas. La auditoría de depuración conserva rawText, text y uncertaintyCount. Una salida compuesta únicamente por los marcadores tratados no se declara voz reconocible. No cambia scorer: [incierto] no se excluye de WER. Nuevos tokens requieren auditoría de vocabulario y caso real.

16/16 comprobaciones de la clase pura Kotlin ejecutadas localmente; última usa TXT real de FLEURS recuperado del ZIP de QA01 (SHA y CRC comprobados), salida exacta sin modificar. No ejecutó motor ni servicio. El parche de servicio está pendiente de compilación Android y prueba de QA05. [Registro](evidence/PREC08_TEXT_POLICY_20261211.json).

```bash
kotlinc app/src/main/java/com/conversor/clases/RecognitionText.kt qa/local/RecognitionTextHostCheck.kt -include-runtime -d /tmp/qa05-text-policy.jar
java -jar /tmp/qa05-text-policy.jar
# Para comprobación 16: pasar el TXT exacto recuperado de QA01, SHA registrado.
```
