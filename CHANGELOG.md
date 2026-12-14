# Cambios de Productempo

## 5.34.0 · En preparación

### Estudio

- Previsión a siete días con atrasados agrupados en hoy y sesiones limitadas a 5, 10 o 20 temas o sin límite.
- Búsqueda sin tildes y filtro por categoría aplicados también al iniciar el repaso.
- Respuesta opcional en memoria, comparación con notas y resumen por valoración.
- Práctica adicional de los temas difíciles o ya completados sin cambiar el calendario.
- Tres ejemplos para probar el flujo sin crear temas. Demo de escritorio disponible con Node.js.

### Correcciones y privacidad

- «Muy fácil» permite terminar un plan al superar el último intervalo.
- Deshacer comprueba el identificador, el estado del tema y el último repaso antes de restaurar progreso y avisos. El botón de estadísticas usa la misma comprobación.
- Si se modifica o elimina un tema del repaso, se descarta la sesión desactualizada. Al importar otra biblioteca se reinician los filtros y la sesión.
- La restauración avisa del vaciado de la papelera. Los mensajes de error de las alarmas ya no incluyen identificadores ni excepciones completas.

### Mantenimiento

- Gradle Wrapper verificado, dependencias de navegador bloqueadas en un archivo de versiones y flujo de comprobación para GitHub Actions.
- Icono monocromo y recursos de texto del editor nativo actualizados.
- Se mantienen el paquete Android, el esquema SQLite 3 y el formato de copia general 6 de la versión 5.33.
