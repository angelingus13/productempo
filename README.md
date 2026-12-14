# Productempo para Android

Organiza tus tareas, reserva tiempo para estudiar y repasa de memoria. Productempo funciona en español, sin cuenta y sin conexión para las funciones de estudio.

**5.34.0** · Android 7.0 o posterior · Java 17 · SQLite · WebView local

[Probar la demo](#probar-la-demo) · [Compilar el APK](#compilar-el-apk) · [Cambios](CHANGELOG.md) · [Privacidad](docs/PRIVACIDAD.md) · [Contribuir](CONTRIBUTING.md)

<p align="center">
  <img src="docs/capturas/aprender.png" width="31%" alt="Aprender con ocho temas pendientes y previsión semanal">
  <img src="docs/capturas/respuesta.png" width="31%" alt="Comparación de la respuesta con las notas en modo oscuro">
  <img src="docs/capturas/resumen.png" width="31%" alt="Resumen de cinco repasos con dos temas para practicar">
</p>

*Capturas de la interfaz web de Android en Chromium, con datos ficticios.*

## Probar la demo

En la aplicación, abre **Aprender → Probar con 3 ejemplos**. Si ya tienes temas, encontrarás la misma opción en el menú de tres puntos. Escribe una respuesta o piensa en ella, pulsa **Mostrar mis notas** y valora el resultado. La prueba no cambia el historial ni los avisos.

También puedes probar estos tres ejemplos en un navegador de escritorio. Con Node.js 24, desde la raíz del proyecto, ejecuta el siguiente comando y abre `dist/productempo.html`.

```sh
node scripts/demo.cjs
```

La demo usa la misma vista de repaso que Android. Es un archivo autónomo, funciona sin conexión y no incluye la base de datos ni los servicios del teléfono. [Ver la pantalla inicial](docs/capturas/ejemplos.png).

## Estudiar con tus propios temas

1. En **Aprender → + Tema**, escribe una pregunta como título y su respuesta como notas. Asigna una categoría si quieres estudiar por asignatura.
2. Elige la fecha del primer repaso y los intervalos en días. La gráfica suma los atrasados a hoy y muestra los seis días siguientes. Se actualiza tras cada valoración.
3. Busca por título, categoría o notas, incluso sin tildes. **Comenzar repaso** selecciona los temas pendientes que coincidan, empezando por los más atrasados. Si tienes más de cinco, puedes elegir 5, 10, 20 o todos.
4. Compara tu respuesta con las notas. Elige **Otra vez**, **Me ha costado**, **Lo recuerdo** o **Muy fácil**. Si te equivocas de botón, puedes deshacer la última valoración mientras siga vigente en la sesión.
5. En el resumen, repite los temas difíciles sin alterar las fechas. La respuesta escrita es opcional, se mantiene al cambiar de pestaña y se borra al valorar, salir del repaso o cerrar la vista.

**Hoy** reúne los pendientes. **Plan** combina tareas y agenda. **Enfoque** incluye un temporizador con descansos y protección opcional frente a distracciones. **Hábitos** permite registrar objetivos y consultar su evolución.

## Compilar el APK

Se necesita JDK 17 y el SDK de Android con plataforma 36 y Build Tools 35.0.0. Abre la carpeta que contiene `settings.gradle` en Android Studio o apunta `ANDROID_HOME` al SDK. La primera compilación descarga dependencias. El repositorio incluye Gradle Wrapper 8.11.1.

| Sistema | Comando en la raíz |
| --- | --- |
| Windows con PowerShell | `.\gradlew.bat assembleDebug` |
| macOS o Linux | `./gradlew assembleDebug` |

El resultado está en `app/build/outputs/apk/debug/app-debug.apk`. Puedes usar **Run** de Android Studio con un emulador de prueba y Android System WebView actualizado. El identificador de aplicación es `com.memora.app`.

**Antes de actualizar un teléfono con datos reales**, exporta una copia. Android exige una firma compatible para actualizar la misma aplicación. Si hay un conflicto de firma, conserva la instalación y prueba en un emulador. La desinstalación puede borrar tus datos.

## Pruebas

Para verificar la lógica Android, el almacenamiento, el puente Java y el APK, ejecuta `./gradlew testDebugUnitTest lintDebug assembleDebug`. En Windows utiliza `.\gradlew.bat`. Los informes se generan en `app/build/reports/`.

Para las pruebas de JavaScript, interfaz y accesibilidad usa Node.js 24 y npm.

```sh
npm --prefix tests ci --ignore-scripts
node tests/node_modules/playwright/cli.js install chromium
npm --prefix tests test
```

En Linux puede ser necesario instalar las bibliotecas de Chromium con `install --with-deps chromium`. La variable opcional `PLAYWRIGHT_EXECUTABLE_PATH` permite usar un navegador local. Las capturas regeneradas se guardan en `screenshots/`, fuera del control de versiones.

[GitHub Actions](.github/workflows/verify.yml) separa las pruebas Android y web. Las pruebas de navegador simulan el puente con Android. Para verificar permisos, alarmas, teclado, lector de pantalla y actualización sigue la [prueba en dispositivo](docs/PRUEBAS.md).

## Datos y servicios

Los temas y las tareas se guardan localmente. Las copias JSON son legibles y una restauración reemplaza datos y vacía la papelera. Consulta [qué se guarda, qué se exporta y qué permisos son opcionales](docs/PRIVACIDAD.md).

La configuración predeterminada deja Google Drive y las compras de Google Play sin configurar. La vista previa de Plus está limitada a compilaciones de depuración. Para estudiar no hacen falta credenciales ni una suscripción.

## Desarrollo

- [Arquitectura y calendario de repaso](docs/ARQUITECTURA.md)
- [Cómo proponer un cambio](CONTRIBUTING.md)
- [Comunicación privada de problemas de seguridad](SECURITY.md)
- [Componentes de terceros](THIRD_PARTY_NOTICES.md)

**Licencia pendiente de elección por el titular.** Este borrador todavía no otorga una licencia de código abierto para el código propio de Productempo.
