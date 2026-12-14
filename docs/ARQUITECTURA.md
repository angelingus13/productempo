# Arquitectura de Productempo

El proceso Android arranca en [SuiteActivity](../app/src/main/java/com/memora/app/SuiteActivity.java). Carga [index.html](../app/src/main/assets/index.html) desde los recursos de la aplicación. La vista usa JavaScript para dibujar las pantallas, con acceso a red y almacenamiento DOM desactivados en la WebView. El puente `Native.call` recibe una acción y un objeto JSON serializado.

| Área | Código principal | Responsabilidad |
| --- | --- | --- |
| Interfaz | [views.js](../app/src/main/assets/views.js) y [app.js](../app/src/main/assets/app.js) | Navegación, formularios, estado cargado y llamadas nativas. |
| Repasos | [study.js](../app/src/main/assets/study.js) y [study-queue.js](../app/src/main/assets/study-queue.js) | Selección, previsión por fecha local, respuestas temporales y práctica. |
| Datos | [DatabaseHelper](../app/src/main/java/com/memora/app/DatabaseHelper.java) y [SuiteStore](../app/src/main/java/com/memora/app/SuiteStore.java) | Transacciones de SQLite, historial, importación y exportación. |
| Edición | [TopicEdits](../app/src/main/java/com/memora/app/TopicEdits.java) | Comprueba el original antes de guardar para evitar sobrescribir cambios. |
| Avisos | [NotificationScheduler](../app/src/main/java/com/memora/app/NotificationScheduler.java) y [SuiteAlarm](../app/src/main/java/com/memora/app/SuiteAlarm.java) | Programación de avisos de repaso y de planificación. |

## De la pregunta al próximo repaso

La cola selecciona temas activos con fecha válida hasta hoy inclusive. La ordenación usa primero la fecha y después el título en español. La previsión representa las fechas actualmente programadas. No predice qué botón elegirá cada persona ni cuenta repeticiones hipotéticas.

El valor base es el intervalo actual del tema, expresado en días. Las fechas se calculan desde el día local de la valoración.

| Valoración | Cambio de paso | Próxima fecha si el plan sigue activo |
| --- | --- | --- |
| Otra vez | Retrocede un paso, hasta cero | Mañana |
| Me ha costado | Conserva el paso | Mitad del intervalo, redondeada hacia abajo, con un mínimo de un día |
| Lo recuerdo | Avanza un paso | Intervalo actual |
| Muy fácil | Avanza un paso | Una vez y media el intervalo, redondeada hacia abajo, con un mínimo de cuatro días |

El plan termina al avanzar más allá del último intervalo. Por ejemplo, con un único intervalo de tres días, «Lo recuerdo» programa primero un repaso dentro de tres días y la siguiente respuesta «Lo recuerdo» o «Muy fácil» completa el plan.

En una sesión real, `review` guarda progreso e historial en una transacción. Devuelve un identificador de un solo uso para `undoReview`. Android comprueba la última operación y el estado del tema antes de revertirla. Si falla la reprogramación de una alarma tras confirmar la transacción, la interfaz muestra un aviso y evita repetir la escritura. La demostración y la práctica adicional no llaman a estas operaciones.

## Persistencia y pruebas

La base local `memora.db` utiliza la versión 3 del esquema. La copia general tiene formato 6 y el lector acepta versiones de 1 a 6. Los números de formato, de esquema y de versión de la app son independientes.

Las pruebas [ReviewSessionTest](../app/src/test/java/com/memora/app/ReviewSessionTest.java), [study-queue](../tests/study-queue.test.cjs) y [study-session](../tests/study-session.test.cjs) cubren respectivamente el puente y SQLite, el calendario y la interacción del navegador.
