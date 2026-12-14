# Componentes de terceros

Los archivos `gradlew`, `gradlew.bat` y `gradle/wrapper/gradle-wrapper.jar` pertenecen a Gradle Wrapper 8.11.1. Se conservan los encabezados de los scripts y se incluyen la [licencia de la distribución Gradle](docs/gradle/LICENSE) y sus [avisos](docs/gradle/NOTICE). El resto de Gradle se descarga al compilar.

Las dependencias Android y de pruebas se descargan por separado y conservan sus propios términos. Para consultar las coordenadas y versiones revisa [build.gradle](app/build.gradle) y el [archivo de dependencias web](tests/package-lock.json).

- La aplicación utiliza Google Play services Auth y Google Play Billing para integraciones opcionales, además de la plataforma de versiones Kotlin.
- Las pruebas utilizan JUnit, Robolectric, Playwright y axe-core. Las dependencias de pruebas no se incluyen en el APK.
- Antes de redistribuir un binario revisa los términos y avisos de sus dependencias directas y transitivas. Puedes obtener el árbol de ejecución con `./gradlew :app:dependencies --configuration releaseRuntimeClasspath`.

Estos avisos se refieren a los componentes indicados. La decisión sobre la licencia del código de Productempo corresponde a su titular.
