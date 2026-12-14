# Cómo contribuir a Productempo

Puedes empezar con un fallo que sepas reproducir, una mejora de accesibilidad o un caso de prueba. Busca primero si ya hay una incidencia abierta. Si hay riesgo de exponer datos o de saltarse permisos, sigue la [guía de seguridad](SECURITY.md).

## Preparar el cambio

1. Crea una rama desde la rama principal y sigue las instrucciones de compilación del [README](README.md). Para trabajar en las funciones locales puedes dejar Drive y las compras sin configurar.
2. Usa un emulador o un perfil de prueba con datos ficticios. Una importación puede reemplazar el contenido existente.
3. Limita la propuesta a un problema. Para corregir un fallo, añade una prueba que lo reproduzca y comprueba que pasa con el cambio.

| Si cambias… | Revisa también… |
| --- | --- |
| Interfaz en `app/src/main/assets/` | Pruebas en `tests/`, navegación atrás, tamaño de texto y lector de pantalla. |
| Lógica Android en `app/src/main/java/` | Pruebas en `app/src/test/java/` y comportamiento con los permisos denegados. |
| Almacenamiento o copias | Actualización desde datos anteriores, exportación e importación y rechazo de copias dañadas sin perder datos. |
| Permisos, red o datos que se conservan | [Privacidad](docs/PRIVACIDAD.md) y explicaciones que ve la persona usuaria. |

## Comprobar y enviar

Desde la raíz, ejecuta `./gradlew testDebugUnitTest lintDebug assembleDebug` en macOS o Linux, o `.\gradlew.bat testDebugUnitTest lintDebug assembleDebug` en PowerShell. Con las dependencias de interfaz y Chromium instalados según el README, ejecuta `npm --prefix tests test`.

Las pruebas de navegador simulan la conexión con Android. Si modificas esa conexión, las alarmas o la protección de enfoque, comprueba el flujo en Android y señala qué dispositivo o emulador usaste.

En la solicitud de cambios explica qué problema resuelves, cómo comprobarlo y qué pruebas no pudiste ejecutar. Revisa los archivos preparados para Git y excluye credenciales, configuraciones locales, copias, informes y capturas con datos reales.
