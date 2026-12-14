# Qué datos usa Productempo

Productempo 5.34.0 funciona sin cuenta. La compilación predeterminada del repositorio deja las compras y Google Drive sin configurar.

## En el dispositivo

Productempo guarda temas, repasos, tareas, proyectos, hábitos, eventos, notas, planes, sesiones de concentración y ajustes en SQLite y preferencias privadas de Android. También conserva borradores, papelera y datos de recuperación. La aplicación no añade cifrado propio.

En **Aprender**, la demostración, el texto de autoevaluación y el desglose de valoraciones solo se mantienen en memoria. Al calificar un repaso real se actualizan el progreso y el calendario. El historial conserva el tema, la hora y el estado anterior del plan para poder deshacer. No guarda la respuesta ni el botón concreto que elegiste.

La vista web carga archivos locales y bloquea las cargas de red. La aplicación no incorpora publicidad ni analítica de uso.

## Permisos y avisos

| Acceso | Para qué sirve |
| --- | --- |
| Notificaciones y vibración | Avisar de repasos, recordatorios y cambios del temporizador. Según los ajustes de Android, el título o la categoría pueden aparecer en la pantalla de bloqueo. |
| Alarmas exactas | Programar avisos puntuales. Sin ese acceso pueden retrasarse. |
| Inicio del dispositivo | Reprogramar avisos tras reiniciar, actualizar la aplicación o cambiar la hora o la zona horaria. |
| Internet | Permitir las integraciones opcionales con Google. |

### Protección de enfoque

Productempo consulta las aplicaciones disponibles para que elijas cuáles bloquear. Excluye funciones esenciales como el teclado, el teléfono y los ajustes. Guarda identificadores de aplicaciones, dominios, perfiles y horarios.

El servicio opcional de accesibilidad puede recibir eventos de ventana y texto y consultar el contenido de la ventana activa. Con tu consentimiento y la protección habilitada, comprueba qué aplicación usas. Las reglas de dominios solo funcionan si el servicio puede leer la barra de direcciones de Chrome. Cuando detecta una coincidencia, vuelve a la pantalla de inicio.

El servicio no guarda ni envía un historial de visitas. Puedes detener la protección en Productempo y revocar el acceso en los ajustes de accesibilidad de Android.

## Copias y eliminación

- **Copia general.** El JSON incluye datos, notas y ajustes. Excluye borradores, papelera y copias de recuperación. Importar reemplaza los datos incluidos, guarda una copia local del estado anterior y **vacía la papelera**. Recupera antes lo que quieras conservar.
- **Copia de protección.** Otro JSON incluye perfiles, horarios y reglas. Restaurarlo desactiva la protección, pausa los horarios y termina el bloqueo independiente.
- **Exportaciones.** El selector de Android permite elegir un destino, incluso en la nube. Los JSON y los informes PDF son legibles sin contraseña.
- **Copias de Android.** El manifiesto permite que el sistema incluya datos privados en copias o transferencias según el dispositivo y sus ajustes.

Puedes eliminar elementos de la papelera en Productempo o borrar el almacenamiento de la aplicación en Android. Los archivos exportados y las copias externas se eliminan por separado.

## Integraciones opcionales

**Google Play** gestiona la compra de Plus cuando está habilitada. Productempo verifica el recibo y guarda los datos de compra, la firma y la fecha de comprobación.

La sincronización manual con **Google Drive** requiere configuración, acceso a Plus y autorización. Productempo consulta el identificador, correo y nombre de la cuenta. Puede guardar versiones de los datos de estudio y planificación, incluidas notas e historial, en la carpeta privada de la aplicación en Drive. El temporizador en curso y los permisos se quedan en el dispositivo. Desconectar la sesión no elimina las copias remotas.
