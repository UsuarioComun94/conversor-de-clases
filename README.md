# Conversor de Clases
Aplicación Android para convertir clases a texto y audio, con reconocimiento integrado y local. Estado: candidato experimental, no distribución estable.

- [Roadmap de cierre](docs/ROADMAP.md)
- [Matriz de QA](qa/MATRIZ_QA.csv)
- [Inventario de dependencias](docs/DEPENDENCIAS.md)

Base de desarrollo: Windows, D:\CU, Gradle Wrapper y JDK 17. CI inicial comprueba Kotlin/lint/unidades sin modelos. La APK distribuible requiere los pesos verificados y la compilación completa local. `site/` contiene una página de estado estática, no un servidor de transcripción.
