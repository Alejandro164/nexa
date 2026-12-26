# Chat de Nexa en producción — notas para retomar

**Estado al 22 de diciembre de 2026, hora de Costa Rica.** La conexión de chat falla de forma intermitente en producción. El cliente entra en modo de respaldo HTTP. Falta identificar en qué punto falla la conexión WebSocket y corregirlo. No se ha modificado Nginx.

**Primer paso pendiente.** Localizar el bloque de Nginx que sirve `nexa.chavescr.com` y revisar los registros de `/comunicacion/ws` de la misma hora que el fallo. Aún no tenemos ese bloque ni el código HTTP de la conexión fallida.

**Instrucción del usuario.** No ejecutar pruebas, ni automáticas ni manuales, sin que lo solicite. Hasta ahora se revisaron código, capturas y registros existentes y se ejecutó `./mvnw compile` con éxito. No se hicieron pruebas ni se cambió la configuración del servidor de producción desde esta sesión.

## Qué observamos

- En **Inicio**, a veces el contador de mensajes no se actualiza hasta entrar a Mensajes. En Chat aparece **«Reconectando…»**. Se trata de la mensajería entre usuarios, independiente del asistente de Inicio y de los avisos de la campana.
- En Chrome se observaron intentos fallidos hacia `wss://nexa.chavescr.com/comunicacion/ws`. La consola mostraba errores repetidos en `componentes.js:144`, donde se crea el socket. La captura de Red mostraba encabezados provisionales, sin código de respuesta visible.
- Una respuesta HTTP normal mostraba `Server: nginx`. Confirma que Nginx participa en la ruta. Falta determinar si gestiona TLS directamente o si hay otro proxy delante. El repositorio no incluye la configuración de ese servidor.
- En el intervalo de registros locales revisado hubo 12 solicitudes WebSocket, 12 respuestas HTTP 101 y ninguna consulta de respaldo del contador de chat. Esto no acredita el comportamiento de producción.

| Solicitud observada | Cuándo aparece |
| --- | --- |
| `/notificaciones/contador` | Cada 20 segundos con la pestaña visible. Es la campana y seguirá consultándose con el socket sano. |
| `/comunicacion/mensajeria/contador?version=…` | Al entrar en respaldo y cada 30 segundos. La primera petición puede ir sin versión. |
| `/comunicacion/mensajeria/{id}/mensajes?version=…` | Sincronización del hilo abierto durante el respaldo o al recuperar la conexión. |
| `enviar` y `mensajes?desde=…` | Envío y recuperación incremental de mensajes. Son normales con WebSocket activo. |

Un **204** en las consultas condicionales indica que la versión no cambió. El indicio de fallo es la repetición periódica de las consultas de respaldo junto con «Reconectando…».

## Cambios ya integrados

El commit `04aff84` de `fix_correccion_chat` se integró en `origin/main` mediante el [PR 66](https://github.com/Alejandro164/nexa/pull/66), commit `67166cc`. GitHub Actions registró el [despliegue 58](https://github.com/Alejandro164/nexa/actions/runs/51241586814) como exitoso a las 21:52 de Costa Rica. La última rama local observada fue `fix_correccion_chat`. Revisar el estado de Git antes de continuar.

- [MensajeriaWebSocketConfig.java](src/main/java/com/chavescr/nexa/config/MensajeriaWebSocketConfig.java) habilita el programador. [MensajeriaSocket.java](src/main/java/com/chavescr/nexa/config/MensajeriaSocket.java) envía ping cada 25 segundos y cierra conexiones con más de 75 segundos sin respuesta. Al conectar envía `LISTO:<versión>:<total>`.
- [NotificacionController.java](src/main/java/com/chavescr/nexa/controller/NotificacionController.java) devuelve `X-Mensajeria-Version` en la consulta de la campana. [componentes.js](src/main/resources/static/js/componentes.js) compara la versión, activa el respaldo y reconecta si el canal queda desactualizado. Si no recibe `LISTO` en 12 segundos también activa el respaldo. Se ajustó la recuperación al volver a estar en línea o regresar a la pestaña.
- [design.md](design.md#chat-en-tiempo-real) documenta el flujo. La conexión pertenece al encabezado y se comparte con Chat. Al ocultar la pestaña se cierra deliberadamente.

## Cómo continuar en producción

1. **Localizar la configuración.** En el servidor de producción, con acceso autorizado, el siguiente comando de solo lectura quedó pendiente.

   ```bash
   sudo grep -R -n 'nexa.chavescr.com' /etc/nginx/
   ```

   Si Nginx está en un contenedor o lo administra un panel, localizar allí la configuración efectiva. Confirmar el destino actual de `proxy_pass`. [docker-compose.prod.yml](docker-compose.prod.yml) publica el puerto interno 8080 de `nexa_prod` en `APP_PORT`, por defecto 8082. La dirección y el puerto reales dependen de dónde se ejecute el proxy.

2. **Revisar registros existentes.** Usar las rutas de `access_log` y `error_log` del dominio. Si se usa el formato combinado habitual y la ruta predeterminada, este comando muestra solo hora y estado.

   ```bash
   sudo awk '$7 ~ /^\/comunicacion\/ws(\?|$)/ {print $4, $5, $9}' /var/log/nginx/access.log | tail -30
   ```

   Correlacionar las horas con los registros de `nexa_prod`. Evitar compartir cookies, credenciales, identificadores de sesión, archivos de entorno o mensajes privados.

3. **Revisar el bloque que realmente atiende la ruta.** Comprobar que conserva `/comunicacion/ws`, el host y el protocolo HTTPS originales y que reenvía `Upgrade` y `Connection` hacia Nexa. Si Nginx termina TLS directamente, las directivas relevantes para una ubicación exclusiva de WebSocket son las siguientes. Conservar el destino y los demás encabezados necesarios de la configuración actual.

   ```nginx
   proxy_http_version 1.1;
   proxy_set_header Upgrade $http_upgrade;
   proxy_set_header Connection "upgrade";
   proxy_set_header Host $host;
   proxy_set_header X-Forwarded-Proto $scheme;
   ```

   Evitar aplicar `Connection "upgrade"` a todas las rutas HTTP. Si TLS termina en otro proxy, comprobar cómo llega el protocolo original. Consultar la [guía oficial de Nginx](https://nginx.org/en/docs/http/websocket.html). No sustituir el bloque completo ni recargar el servicio sin revisar antes la configuración real y acordar la intervención.

4. **Decidir según la evidencia.** Un 400 orienta a revisar la negociación del protocolo. Ante 302, 401 o 403 revisar redirección al login, origen, sesión y dirección activa. Un 502 o 504 orienta al destino del proxy. Si hay 101 pero se corta, revisar si llegó `LISTO`, la duración y el motivo de cierre. Producción valida la sesión en Redis al enviar avisos. Buscar en los registros «No se pudo comprobar la sesión de mensajería» y «No se pudo actualizar el contador de mensajes». Si Nginx no registra el intento, revisar el punto de entrada anterior y la ruta de los registros.

5. **Criterios de cierre cuando se autorice la verificación.** Con la pestaña visible, Chrome debe mostrar 101 y el mensaje `LISTO`. Debe desaparecer «Reconectando…», actualizarse el contador en Inicio sin abrir Mensajes y cesar las consultas periódicas de respaldo. La consulta de la campana seguirá activa. Tener presente que el perfil de producción configura hasta un día de caché para los recursos estáticos.
