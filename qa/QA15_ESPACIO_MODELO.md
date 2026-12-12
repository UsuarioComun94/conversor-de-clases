# QA15 — espacio antes de inicializar Parakeet (candidata)
Base de preparación: `473631703c644fe87fd4bb2ea91534d114e04a7d`. Rama aislada, no fusionar sin aceptación.

- Antes de abrir o copiar los pesos faltantes o inválidos, el espacio requerido se calcula como la suma de sus tamaños máximos más una reserva de 32 MiB para esta fase. No cuenta el caché anterior como espacio recuperado. Un caché completo no se vuelve a copiar. Se conserva el rango preexistente para tokens; no se cambian pesos, configuración ni binarios.
- Mientras se copia, cada asset pasa a un temporal único del mismo directorio. El tamaño escrito está acotado; solo se reemplaza el archivo anterior por movimiento atómico tras validar tamaño. No hay borrado previo del caché anterior. Al fallar se limpia únicamente el temporal propio cuando el proceso sigue activo. El conjunto completo no es una única transacción; un asset válido ya instalado puede permanecer después de un fallo posterior.
- Si falla la preparación del modelo, el TXT anterior queda intacto y no se presenta como parcial del nuevo trabajo. El progreso se confirma tras guardar el TXT. Este cambio no modifica la extracción ni afirma preservar la salida M4A anterior en modo Ambos.
- No certifica reinstalación con almacenamiento agotado, muerte abrupta, presupuesto total del video/salidas, limpieza después de un cierre forzado, ni timeout o recuperación en Android.

## Evidencia
Compilación Kotlin 2.3.0 (SDK 36, clases del AAR fijado 1.13.6, stub de recursos generado solo para compilar en host). JUnit 4.13.2, 7/7: cálculo, desbordamiento, caché existente, espacio exacto y un byte por debajo, tamaño incorrecto e interrupción con limpieza. No se usó emulador, Android físico ni GitHub Actions. No se cierra QA15.

En Android, una vez disponible un entorno autorizado: probar espacio apenas suficiente/insuficiente, escritura interrumpida conservando archivos previos, presupuesto M4A y TXT, cierre forzado y timeout del foreground service. No llenar de datos el teléfono de uso diario para validar esto; usar una instancia de QA aislada.
