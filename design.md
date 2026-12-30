# Nexa — Documento de Diseño

Nexa (Núcleo de Experiencia Académica) es la plataforma de gestión de un centro educativo costarricense. Este documento describe el sistema tal como está en el código. `AGENTS.md` recoge las reglas cortas que hay que cumplir al editar. Si un párrafo de aquí y el código discrepan, manda el código y se corrige este archivo.

## 1. Visión

La interfaz es una SPA de servidor: Thymeleaf pinta el HTML y HTMX sustituye `.content-area` sin recargar el shell (sidebar, topbar, toast). Alpine.js guarda el estado de la pantalla (pestaña activa, modal abierto, filtros). No hay bundler ni `node_modules`.

Los textos de la interfaz y los mensajes de validación están en español.

### Stack

| Capa | Tecnología |
|---|---|
| Framework | Spring Boot 4.0.6, Spring MVC, Spring Security, Spring Data JPA |
| Templates | Thymeleaf + Layout Dialect (`nz.net.ultraq.thymeleaf:thymeleaf-layout-dialect`) + `thymeleaf-extras-springsecurity6` |
| Interacción | HTMX 1.9.12 + Alpine.js 3.13.8 (CDN, en `templates/index.html`) |
| Base de datos | PostgreSQL 15 |
| Sesión y caché en prod | Redis 7 (`spring-session-data-redis`) |
| Correo en dev | Mailpit |
| Build | Maven wrapper, Java 17 |
| Contenedores | `docker-compose.yml` (dev), `docker-compose.prod.yml` (prod) |

## 2. Decisiones que el código sigue

### SPA con Thymeleaf + HTMX

Cada pantalla es una vista Thymeleaf. HTMX pide el mismo `GET` con el header `HX-Request: true` y el controller devuelve un fragmento. El sidebar usa `hx-get`, `hx-target=".content-area"`, `hx-swap="innerHTML"` y `hx-push-url="true"`.

El contenedor `.content-area` envuelve el `main` del módulo tanto en la carga inicial como en la navegación HTMX. Su atributo `hx-history-elt` limita la restauración con Atrás y Adelante al módulo. La cabecera y los menús permanecen montados. El historial guarda también el título y subtítulo para sincronizar la cabecera. Las copias se descartan al cargar un documento completo o cambiar de dirección o estudiante.

Cuando se inicia otra navegación, el shell cancela el GET pendiente que apunta a `.content-area`. Las escrituras y las solicitudes a paneles internos siguen su curso.

### Instalación como PWA

El login y el shell incluyen `layout/pwa :: instalacion`. El manifiesto público `/manifest.webmanifest` define los iconos y abre Nexa en una ventana independiente desde `/` para conservar la resolución de sesión y dirección. `PwaConfig` registra el tipo MIME del manifiesto.

El navegador requiere HTTPS para ofrecer la instalación, con la excepción de desarrollo en `localhost` o la dirección de loopback. Para acceder desde otro dispositivo se necesita HTTPS con un certificado válido para ese dispositivo.

El servicio `/sw.js` muestra un aviso con la opción de reintentar si falla la conexión al abrir una página. No almacena datos escolares ni intercepta solicitudes HTMX o escrituras. Nexa requiere conexión para consultar y editar información.

### Layout Dialect

`templates/index.html` es el shell: CSS global, HTMX, Alpine, meta CSRF, sidebar, topbar y toast. Las páginas hijas declaran `layout:decorate="~{index}"` e inyectan `page-title`, `page-subtitle`, `content` y, cuando hace falta, `head-extra`.

### Controller → Service → Repository

El controller habla HTTP y HTMX. El service tiene la regla de negocio y la transacción. El repository es una interfaz Spring Data. Un controller nuevo no inyecta un repository. Hay controllers antiguos que sí lo hacen; ese atajo no se extiende.

### DTO solo cuando aporta

Un formulario simple se enlaza a la entidad. Se crea un DTO de escritura cuando hay mass-assignment, validaciones distintas entre crear y editar, o hay que aplanar relaciones. El mapeo vive en el service.

Para pintar una vista que junta varias tablas se usa un DTO de lectura (`dto/Fila*`, `Vista*`, `Panel*`). Eso no obliga a crear un DTO de escritura.

### Transacciones con rollback explícito

Spring solo revierte `RuntimeException`. Por eso la escritura lleva `@Transactional(rollbackFor = Exception.class)` y la lectura `@Transactional(readOnly = true, rollbackFor = Exception.class)`.

### Consultas

Los repository son `JpaRepository` (u otra interfaz Spring Data) con métodos derivados o `@Query`. `JdbcTemplate` aparece en seeders y en `DatabaseIndexInitializer`, no en los repository de dominio. No hay procedimientos almacenados ni carpeta `src/main/resources/db/`.

## 3. Tenencia

Una `Institucion` es el centro (cédula jurídica, nombre). Una `Direccion` es una sede u oferta educativa de esa institución (`oferta`, `principal`, código). El usuario tiene muchas direcciones y una dirección tiene muchos usuarios.

La sesión trabaja con una dirección a la vez:

| Clave | Contenido |
|---|---|
| `SESSION_DIRECCION_ID` | Dirección activa. Es el filtro de tenant de casi todas las consultas. |
| `SESSION_DIRECCION_NOMBRE` | Nombre que muestra el shell. |
| `SESSION_USUARIO_ID` | Id del usuario autenticado. |
| `SESSION_PUEDE_CAMBIAR_INSTITUCION` | El shell lo recuerda para no repetir la consulta en cada fragmento HTMX. |
| `SESSION_GESTION_MATERIA_ID` | Materia elegida en Gestión Académica. |
| `SESSION_GESTION_NIVEL_ID` | Sección elegida en Gestión Académica. |

Los atributos del `Model` no usan el prefijo `SESSION_`.

`SesionDireccionService.resolver` corre en el login y en `GET /`. Si hay una sola dirección, la selecciona. Si hay varias, intenta la última elegida. `ROLE_ADMIN` puede seguir sin dirección (solo Inicio y Administración). `ROLE_SYSTEM_CONFIG` lista todas las instituciones; el resto, solo las suyas. Si un controller necesita dirección y no está en sesión, lanza `DireccionNoSeleccionadaException`.

Toda consulta de datos escolares filtra por `SESSION_DIRECCION_ID` y, antes de actualizar o borrar, comprueba que la fila pertenece a esa dirección.

## 4. Roles y autorización

Roles en `Rol.nombre` y en `DataInitializer`:

| Rol | Qué abre |
|---|---|
| `ROLE_SYSTEM_CONFIG` | Configuración de plataforma, usuarios, seguridad, direcciones, preferencias de cuenta. Ve todas las instituciones. |
| `ROLE_ADMIN` | Operación de la dirección y los módulos marcados solo para administración. Puede entrar sin dirección elegida. |
| `ROLE_DIRECTOR` | Operación de su dirección, incluida la configuración académica e institucional. |
| `ROLE_DOCENTE` | Aula: gestión académica de sus materias, conducta, notas, classroom, contacto. |
| `ROLE_ESTUDIANTE` | Consulta: horario, classroom, rendimiento, chat, nube, comedor, impresiones. |
| `ROLE_PADRE` | Lo mismo que el estudiante en consulta, más reuniones. |

La matriz exacta está en `SecurityConfig.filterChain`. Reglas para tocarla:

- El authority ya trae el prefijo `ROLE_`. Se usa `hasAuthority` / `hasAnyAuthority`, nunca `hasRole`.
- El primer `requestMatchers` que coincide gana. Una ruta nueva va **antes** de `.anyRequest().authenticated()`. Si no, cualquier sesión la abre.
- El ítem del sidebar repite el mismo corte con `sec:authorize` y con `x-show="ve('admin director docente estudiante padre')"`. `ve()` lee el modo “Ver el menú como” de `layout/aside.html` (admin, system, director, docente, estudiante, padre, auxiliar, guarda). `sec:authorize` lee el rol real. Hacen falta los dos: uno decide si el HTML existe y el otro si el modo de vista lo muestra.
- El alcance fino (un docente solo ve sus materias, un padre solo ve a sus hijos) vive en el service, no en `SecurityConfig`. Ejemplo: `MenuController.docenteIdSiAplica`, `HorarioConsultaService`, `ClassroomService`.

El principal inyectado con `@AuthenticationPrincipal` es `CustomUserDetails`. `UserDetailsServiceImpl` carga el `Usuario` por email, usuario o cédula y lo envuelve. El parámetro del formulario de login se llama `email`.

CSRF es el repositorio de sesión. No hay `CookieCsrfTokenRepository`. El shell publica `_csrf` y `_csrf_header`, y `htmx:configRequest` copia el token a cada request HTMX.

Sesión: 60 minutos. En dev, en memoria. En prod, Redis, cookie `SESSION`, HttpOnly, SameSite Lax (`RedisSessionConfig`). Una sesión expirada durante un request HTMX responde 200 con `HX-Redirect` a `/login?expired`, para que navegue el browser entero. Un 403 HTMX redirige igual a `/inicio`.

## 5. Backend

```
com.chavescr.nexa/
├── ProyectoApplication.java
├── config/        # seeders @Profile("dev"), CacheConfig, RedisSessionConfig, WebMvcConfig, jobs
├── controller/    # @Controller
├── dto/           # modelos de vista y, cuando aplica, de escritura
├── entity/        # una entidad por tabla
├── exception/     # DireccionNoSeleccionadaException, GlobalExceptionHandler, correo y WhatsApp
├── repository/    # interfaces Spring Data
├── security/      # SecurityConfig, CustomUserDetails, UserDetailsServiceImpl, login handlers
└── service/       # un paquete plano
```

No hay subpaquetes de service ni de controller. Un módulo nuevo no crea un paquete nuevo: crea las clases en esos paquetes y la carpeta de templates.

### Controllers

- `@Controller` y `@RequestMapping("/ruta")`. Inyección con `@Autowired` en campos. `MenuController` usa constructor; los nuevos siguen el `@Autowired` de campos.
- El shell de varios módulos está en `MenuController`. Las acciones de ese módulo están en otro controller con el mismo prefijo de URL (`/gestion-academica` en `MenuController`, `/gestion-academica/asistencia` en `AsistenciaController`). Hay que buscar el prefijo completo antes de agregar un método.
- Página del módulo: si `HX-Request` es `"true"`, `"carpeta/index :: htmx-content"`; si no, `"carpeta/index"`.
- Tab, lista o modal: siempre `"carpeta/archivo :: content"` o `":: form-content"`, sin mirar `HX-Request`.
- Una mutación HTMX devuelve el fragmento actualizado. El mensaje al usuario va en `HX-Trigger`.
- Un POST de página completa (control de acceso) sí redirige con `RedirectAttributes` y `successMsg` / `errorMsg`. Esos atributos los pinta la propia vista, no el toast global.
- `@ResponseBody` queda para streaming de archivos y para las búsquedas JSON que ya existen en Nube, visitas y estudiantes.

`GlobalModelAttributesAdvice` llena notificaciones, `sinDireccionAdmin`, el menú de direcciones y si el asistente está disponible. En un request HTMX no vuelve a consultar el menú: el shell no se redibuja.

### Services

`@Service`. Constructor con `private final`. Escritura y lectura con el `@Transactional` de la sección 2. El mensaje de una regla rota es `IllegalArgumentException` en español; el controller lo muestra.

### Excepciones

| Clase | Uso |
|---|---|
| `DireccionNoSeleccionadaException` | Falta `SESSION_DIRECCION_ID`. `GlobalExceptionHandler` responde redirect a `/`, con `HX-Redirect` si es HTMX. |
| `CorreoEnvioException`, `WhatsAppApiException` | Fallos de esos canales. Las atrapa el controller del módulo. |
| `IllegalArgumentException` | Regla de negocio. |

`GlobalExceptionHandler` no convierte el resto de las excepciones en flash messages.

### Perfiles

| Archivo | Qué fija |
|---|---|
| `application.properties` | Nombre, `spring.profiles.active=dev`, sesión 60m, multipart 100MB. OSIV sigue activo: las vistas recorren lazy loads. No se desactiva. |
| `application-dev.properties` | `ddl-auto=update`, SQL en log, sesión y caché en memoria, Thymeleaf y estáticos desde `file:src/main/resources/`, DevTools con restart y LiveReload (polling 2s), `ruta.recursos`, SMTP a Mailpit, clave de WhatsApp de desarrollo. |
| `application-prod.properties` | `ddl-auto=validate`, Thymeleaf con caché, Redis, gzip, `ruta.recursos`, SMTP y `WHATSAPP_ENCRYPTION_KEY` por entorno. |

`CacheConfig` (TTL 15 min) y `RedisSessionConfig` solo existen con `@Profile("prod")`.

## 6. Frontend

### Diseño responsive y espaciado

El bloque «Espaciado responsive de Nexa» de [style.css](src/main/resources/static/css/style.css) define los rangos y las medidas compartidas en `:root`. Están disponibles en todas las páginas que cargan esa hoja, incluidos los fragmentos HTMX del layout principal. **La adopción es por pantalla.** Las vistas existentes conservan sus estilos hasta que usen estas variables.

| Rango | Ancho del viewport en píxeles CSS | `--nexa-breakpoint` |
|---|---|---|
| Móvil | Menos de 768 px | `mobile` |
| Tablet | Desde 768 px hasta menos de 1024 px | `tablet` |
| PC | Desde 1024 px | `pc` |

La base es móvil. Cada `@media (min-width: …)` cambia solo los valores que difieren del rango anterior. Para cambiar un corte global, edita su `min-width` en ese bloque. CSS no admite `var()` en las condiciones de `@media`. Las vistas que usan las medidas compartidas reciben los cambios sin repetir esos cortes. Si JavaScript necesita consultar el rango activo, usa `getComputedStyle(document.documentElement).getPropertyValue('--nexa-breakpoint').trim()`.

#### Medidas compartidas

El CSS usa `rem` para que las medidas acompañen el tamaño de letra raíz. La tabla muestra el equivalente en píxeles con una raíz de 16 px. Los valores horizontales y verticales se aplican **por lado**.

| Variable | Uso | Móvil | Tablet | PC |
|---|---|---:|---:|---:|
| `--nexa-page-x` | Relleno horizontal del área de contenido y alineación de la barra superior | 12 | 20 | 24 |
| `--nexa-page-y` | Relleno superior e inferior del área de contenido | 12 | 16 | 16 |
| `--nexa-section-gap` | Separación entre secciones o margen entre pestañas y panel | 16 | 20 | 24 |
| `--nexa-panel-padding` | Relleno interior de tarjetas y cuerpos de modal | 12 | 16 | 24 |
| `--nexa-header-y` | Relleno vertical de encabezados de tarjetas y modales | 12 | 16 | 20 |
| `--nexa-field-gap` | Separación entre campos de formulario | 12 | 16 | 16 |
| `--nexa-action-gap` | Separación entre botones o filtros relacionados | 8 | 10 | 12 |
| `--nexa-control-min-height` | Altura mínima de campos, filtros y botones de acción | 44 | 44 | 40 |
| `--nexa-cell-x` | Relleno horizontal de celdas y encabezados de tabla | 12 | 16 | 24 |
| `--nexa-cell-y` | Relleno vertical de celdas y encabezados de tabla | 10 | 12 | 16 |
| `--nexa-modal-margin` | Distancia mínima al borde de la ventana mediante el relleno del fondo del modal | 8 | 16 | 16 |

En un móvil de 360 px, los márgenes de página dejan 336 px de ancho. Una tarjeta con el relleno estándar deja 312 px interiores antes de descontar bordes. Para aprovechar ese espacio, aplica el relleno de página una sola vez en el contenedor exterior. En móvil y tablet conserva la altura de los controles aunque los botones pasen a otra línea. En PC mantén la separación vertical moderada para que quepan más filas.

Al adoptar las variables, elige `gap` en un contenedor flex o grid, o un margen entre bloques en flujo normal. Evita sumar ambos en la misma separación.

```css
.secciones { display: grid; gap: var(--nexa-section-gap); }
.panel { padding: var(--nexa-panel-padding); }
.acciones { display: flex; flex-wrap: wrap; gap: var(--nexa-action-gap); }
.pestanas + .panel { margin-block-start: var(--nexa-section-gap); }
```

Si el diseño depende del ancho disponible dentro de un panel, usa `@container`. La barra lateral puede reducir ese ancho incluso en PC. Los cortes de 640 y 760 px de [tablas en pantallas pequeñas](#pantallas-pequeñas) son ajustes locales. Los modales de Classroom mantienen sus [reglas específicas](#modales-de-classroom).

### Cómo evitar patrones genéricos de interfaces generadas con IA

Antes de crear o modificar una vista, identifica quién la usa, qué necesita hacer y qué pantalla de Nexa ya resuelve una tarea similar. Reutiliza sus componentes, la tipografía heredada y las variables de [estilos globales](src/main/resources/static/css/style.css). Aplica estas pautas a la parte que estás cambiando.

| Evita | En Nexa |
|---|---|
| Una portada con saludo, título repetido y texto promocional antes de cada listado | Aprovecha el título de la barra superior. Empieza con la búsqueda, los filtros y los datos. En Classroom, la materia y la sección sí ayudan a identificar dónde se va a publicar. |
| Tarjetas dentro de tarjetas o tres columnas idénticas para cualquier contenido | Para comparar estudiantes usa la [tabla de Expedientes](src/main/resources/templates/estudiantes/expedientes/lista.html). En el tablón cada anuncio puede tener su propia tarjeta. Agrupa autor, adjuntos y reacciones con espacio y divisores. |
| Degradados decorativos, brillos, sombras intensas y un color distinto para cada dato | Reserva `var(--primary)` para la acción principal y usa el color de la materia para identificar la clase. Acompaña los estados con texto legible, como «Entregada» o «Pendiente». |
| Botones, etiquetas redondeadas e íconos llamativos con el mismo peso visual | Destaca «Publicar». Mantén «Cancelar» en segundo plano. Sigue el [selector de orden del tablón](src/main/resources/templates/classroom/clase/tablon/tablon.html) para acciones auxiliares discretas. Conserva el valor elegido, la flecha, el nombre accesible y el foco visible. |
| Frases de relleno, instrucciones que repiten el botón y menús con opciones de adorno | Usa verbos concretos como «Ver detalles» o «Guardar cambios». Explica solo lo que afecta a la decisión, como quién verá un anuncio o qué se perderá al eliminarlo. Muestra acciones disponibles para el rol actual. |
| Cifras de ejemplo, gráficos sin datos y animaciones para llenar espacios vacíos | Muestra datos reales. Distingue entre carga, ausencia de registros, filtros sin coincidencias y error. Indica cómo continuar cuando haya una acción posible. |

**Revisión antes de entregar.** ¿Se distingue la acción principal? ¿Cada bloque ayuda a identificar, comparar o actuar sobre los datos? ¿Siguen siendo legibles los nombres largos y accesibles los controles en un ancho reducido? Al simplificar, conserva las etiquetas de los campos, el contraste y el foco de teclado.

Estas pautas adaptan las guías de [OpenAI sobre interfaces de trabajo](https://developers.openai.com/api/docs/guides/frontend-prompt) y [Anthropic sobre patrones visuales repetitivos](https://platform.claude.com/docs/en/build-with-claude/prompt-engineering/claude-prompting-best-practices#frontend-design). En [un estudio con 92 participantes](https://arxiv.org/abs/2605.15124), los prototipos generados con IA recibieron buenas valoraciones de usabilidad y eficiencia, pero valoraciones neutras o negativas de originalidad e innovación.

### Árbol

```
templates/
├── index.html                 # shell
├── layout/                    # aside, sidebar, header, toast, notificaciones
├── auth/login.html            # sin decorador
├── fragments/                 # trozos reutilizables (preview de archivo, tabla de instituciones)
├── {modulo}/
│   ├── index.html             # página decorada: th:block htmx-content + main
│   ├── formulario.html        # modal, th:fragment="form-content", cuando aplica
│   └── {tab}/
│       └── {tab}.html         # th:fragment="content"
└── componentes/               # catálogo visual en /componentes (ROLE_ADMIN)
```

La carpeta repite la ruta del controller: `/personal/regimen/todos` → `templates/personal/regimen/todos/todos.html`. Un sub-módulo repite la forma del módulo. Referencia real: `templates/personal/regimen/`.

```
personal/regimen/
├── index.html                 # th:fragment="content", x-data, sub-tabs, modal
├── formulario.html
├── todos/todos.html           # th:fragment="content"
├── llamadas/llamadas.html
├── amonestaciones/amonestaciones.html
└── procesos/procesos.html
```

`index.html` de un sub-módulo cargado como tab no lleva `layout:decorate`. Solo el `index.html` que abre el sidebar es página decorada.

### Página decorada

```html
<html layout:decorate="~{index}">
<body>
    <h2 layout:fragment="page-title">Título</h2>
    <p layout:fragment="page-subtitle">Subtítulo</p>

    <th:block th:fragment="htmx-content">
        <h2 id="topbar-page-title" hx-swap-oob="true">Título</h2>
        <p id="topbar-page-subtitle" hx-swap-oob="true">Subtítulo</p>
        <main layout:fragment="content">
            ...
        </main>
    </th:block>
</body>
</html>
```

El `th:block` es el fragmento HTMX, no el `<main>`. Los dos nodos con `hx-swap-oob="true"` actualizan el topbar, que está fuera de `.content-area`. Sin ellos, al cambiar de módulo el título se queda en el anterior.

### Tabs

Nivel 1, dentro del `<main>` decorado (`personal/index.html`, `agenda/index.html`, `configuracion-academica/index.html`):

- `x-data="{ activeTab: '...' }"`.
- Botones `.config-tab-btn` con `:class`, `@click`, `hx-get`, `hx-target="#...-content"`, `hx-swap="innerHTML"`.
- El panel tiene `hx-get` del primer tab y `hx-trigger="load"`, o un `th:replace` del primer fragmento.
- Alpine solo cambia la clase `.active`. HTMX trae el HTML.
- El CSS de `.config-tabs-container`, `.config-tabs`, `.config-tab-btn` y `.tab-pane` se copia en un `<style>` de esa página. Ya está en los módulos citados.

Nivel 2, dentro del fragmento (`personal/regimen/index.html`):

- El `x-data` del fragmento guarda `subTab`, `modalOpen` y las funciones (`abrirForm`, `eliminar`, `cambiarEstado`).
- Esas funciones no van a un `<script>` suelto ni a `Alpine.data()`.
- El primer panel entra con `th:replace`. Los siguientes, con `hx-get` al endpoint del sub-tab.
- No se anida otro `x-data`: el interno no ve las funciones del padre.

### Tablas de datos

Para crear o modificar una tabla de listado, sigue el patrón de `/estudiantes`. Consulta [la barra de filtros de Expedientes](src/main/resources/templates/estudiantes/expedientes/directorio.html), [la tabla y el paginador de Expedientes](src/main/resources/templates/estudiantes/expedientes/lista.html), [las acciones de Matrícula](src/main/resources/templates/estudiantes/matricula/lista.html) y [las filas de Relaciones Familiares](src/main/resources/templates/estudiantes/familiares/lista.html).

#### Estructura y diseño

Dentro de `.module-card`, coloca primero la barra de filtros, luego la tabla y al final la paginación. Reutiliza las clases globales de Nexa. Los estilos `.est-*` de [Estudiantes](src/main/resources/templates/estudiantes/index.html) son locales al módulo. En otros módulos adapta esos estilos dentro del HTML de la pantalla.

| Elemento | Regla |
|---|---|
| Barra y pie | Fondo `#f8fafc`, separadores de 1 px `#e2e8f0` y controles que puedan pasar a otra línea. Buscador y filtros de al menos 40 px de alto, con foco visible en `var(--primary)`. Acción principal a la derecha. |
| Tabla | Usa `.table-container` con `<table class="table">`, `<thead>`, `<th scope="col">` y `<tbody>`. Ocupa el ancho disponible. Mantén la barra y el pie fuera del desplazamiento horizontal. |
| Filas | Encabezados breves de `0.75rem`, texto de `0.875rem`, divisores sutiles y resaltado suave al pasar el puntero. Destaca el nombre en la primera columna. Usa texto secundario para datos complementarios y «—» para valores ausentes. |
| Estados y relaciones | Usa etiquetas compactas con texto legible, como «Activo» o «Inactivo». Si una celda contiene muchos vínculos, muestra los dos primeros y permite desplegar «Ver N más» y «Ver menos». |
| Acciones | Última columna alineada a la derecha con `.table-actions`. Coloca primero la consulta y al final las acciones destructivas. Cada botón de ícono lleva `aria-label` y una ayuda visible al pasar el puntero o recibir foco. |

#### Búsqueda, actualización y permisos

- Busca en todo el conjunto autorizado antes de paginar. Si hay varias columnas de búsqueda, ofrece «Todas» y adapta el texto de ayuda al campo elegido. Permite borrar la consulta y limpiar los filtros activos.
- Para búsquedas remotas, espera 300–350 ms tras la última pulsación. Al presionar Enter, busca de inmediato. Mantén el formulario fuera del fragmento que HTMX sustituye para conservar el foco. Usa `hx-indicator` en los resultados y `hx-sync` con `replace` si pueden solaparse solicitudes.
- Distingue «Cargando…», «Aún no hay registros» y «No se encontraron coincidencias con los filtros aplicados». Para una tabla vacía, usa una celda `.table-empty` con `colspan` igual al número de columnas visibles.
- Muestra solo acciones autorizadas y valida rol y dirección en el servidor. Si el estado se puede cambiar, usa un botón. Antes de eliminar o desactivar, confirma el registro y explica el efecto sobre sus datos.

#### Paginación

- En listados que pueden crecer, empieza con **10 filas** y ofrece **10, 25 y 50** en el selector «Filas». Muestra a la izquierda el intervalo y el total filtrado («Mostrando 11–20 de 36 estudiantes»). Con una sola página conserva el intervalo y el selector. Sin resultados oculta el pie.
- A la derecha usa `<nav>` con nombre accesible, `.pagination` y botones `.pagination-item`. Deshabilita «Anterior» y «Siguiente» en los extremos. Marca la página actual con `.active` y `aria-current="page"`. Hasta siete páginas muestra todas. Con más, muestra la primera, la última, la actual y sus vecinas con «…» en los saltos.
- Al cambiar la búsqueda, un filtro o el tamaño, vuelve a la página 1. Al paginar, cerrar una ficha o actualizar una fila, conserva filtros y tamaño. Mantén la página actual tras una edición y vuelve a la última válida si desaparece la última fila de una página.

#### Pantallas pequeñas

A 640 px o menos, deja que el buscador y la acción principal ocupen todo el ancho. Ajusta filtros y paginación en varias líneas. Si las columnas deben conservarse juntas, limita el desplazamiento horizontal a `.table-container`. Para filas con datos agrupados, sigue [Relaciones Familiares](src/main/resources/templates/estudiantes/familiares/directorio.html), que a 760 px o menos apila los datos, mantiene los encabezados accesibles y deja las acciones a la vista.

### Modales

**Todo modal de Nexa debe usar el diseño del sistema**, incluidas las confirmaciones de eliminación, desactivación y anulación. No uses los diálogos nativos del navegador (`alert()`, `confirm()`, `prompt()`), `hx-confirm` ni la presentación predeterminada de `<dialog>`. Para avisos informativos usa el toast del sistema.

Antes de una acción destructiva, identifica el registro y explica la consecuencia en español. Ofrece una X, **Cancelar** con el foco inicial y un botón principal con el verbo de la acción, como **Eliminar**. Solo ese botón envía la solicitud. Escape, Cancelar y la X descartan la confirmación y devuelven el foco al origen. El clic en el fondo también la descarta salvo en Classroom y Agenda. En Agenda, todos los modales permanecen abiertos al tocar o hacer clic fuera de ellos. Si se abrió desde otro modal, conserva su contenido, el desplazamiento y lo escrito. El foco y el teclado deben actuar solo sobre el diálogo superior.

El botón pide `hx-get="/ruta/form"` hacia `#modal-container` y abre el flag de Alpine (solo si `event.detail.successful`). El contenedor escucha `@close-modal.window` y Escape. El fragmento del formulario es `form-content`. Al guardar, el controller devuelve la lista actualizada o, si hay error de validación, reescribe el modal con `HX-Retarget` y `HX-Reswap` (comprobar `!event.detail.xhr.getResponseHeader('HX-Retarget')` antes de cerrar el modal).

Estilo obligatorio de modales: **minimalistas**, sin fondos de color ni elementos visuales innecesarios. Superficie blanca (`#ffffff`), borde fino (`#e2e8f0`), divisores sutiles, tipografía limpia y botones sobrios usando el azul del sistema (`var(--primary)`) para la acción principal (evitar franjas rojas superiores, cajas con relleno de color o íconos decorativos llamativos). Referencia: `templates/estudiantes/components/confirmar-desactivar.html` y `templates/estudiantes/expedientes/ficha.html`.

#### Modales de Classroom

Estas reglas aplican a todos los roles y a todos los modales de Classroom, incluidos los de creación, edición y detalle. El redactor de anuncios del tablón sigue integrado en la página.

- Reutiliza `.modal-backdrop.cr-modal`, `.modal-dialog.cr-publicacion` y `modalClassroom()` de `templates/classroom/clase/index.html`. El diálogo ocupa el **95 % del ancho disponible, con un máximo de 1100 px**. El fondo no lleva relleno horizontal. No definas anchos propios por tipo de publicación.
- La altura máxima es `calc(100dvh - 2rem)`. Mantén visibles el encabezado y el pie de acciones cuando exista. El cuerpo se desplaza verticalmente. Usa `@container` para reorganizar campos, adjuntos, filtros y entregas según el ancho real. En pantallas estrechas, apila los campos y conserva las etiquetas de calificación. Los títulos largos deben ajustarse sin desplazar los controles.
- Usa `classroom/clase/comunes :: cabeceraModal(vista, titulo)` con `'detalle'`, `'formulario'`, `'ficha'`, `'comentarios'`, `'revision'` o `'confirmacion'` según corresponda. Siempre muestra el título, el **menú de tres puntos (⋮)** y una **X independiente** con nombre accesible. En formularios el menú permite adjuntar archivos y agregar enlaces. En detalles permite copiar el enlace. Solo `ctx.rol.docente` puede editar y eliminar desde el detalle. Confirma antes de eliminar y conserva los permisos del servicio.
- Reutiliza `classroom/clase/comunes :: confirmacion` y `confirmacionClassroom()` para confirmar acciones. En el botón de origen define `data-cr-confirmar` con el título, `data-cr-mensaje` con la pregunta, `aria-haspopup="dialog"` y `hx-trigger="crConfirmado"`. Mantén en ese botón la URL y el destino HTMX. La confirmación se monta junto a la clase para mantener abierto el modal de origen.
- Cada comentario tiene un menú ⋮ para copiar el texto. Solo el docente o el estudiante autor puede eliminarlo. La confirmación muestra un extracto del comentario y conserva el borrador de la conversación.
- En el tablón, muestra los contadores de «Me gusta» y comentarios de cada anuncio. Abre la conversación en un modal con desplazamiento interno y mantén el campo de escritura en el pie. Docentes y estudiantes pueden participar. El tablón y la conversación cargan de 10 en 10 con «Ver más», desde lo más reciente por defecto.
- El selector del tablón ofrece «Más recientes», «Más antiguas» y «Más reacciones». Cuenta los «Me gusta» y desempata por fecha más reciente. Aplica el orden antes de paginar, consérvalo al cargar más publicaciones y actualiza solo la lista al cambiarlo para mantener el borrador del anuncio.
- Al crear o editar anuncios, reutiliza `adjuntosClassroom()` y `classroom/clase/comunes :: recursos` para seleccionar o arrastrar archivos y agregar enlaces. Admite hasta 10 adjuntos en total y muestra el progreso del envío.
- Guarda los archivos nuevos de anuncios en Cloudflare R2 bajo el prefijo de la dirección y `classroom/{claseId}/anuncios/{publicacionId}/`. Regístralos únicamente en `ClassroomAdjunto`. Nunca crees un `NubeNodo` ni los indexes en el explorador de Nube Nexa. Valida el acceso a la clase antes de firmar la descarga y conserva la lectura de archivos locales anteriores.
- En la cabecera de la conversación usa el nombre del autor y la fecha del anuncio. Omite el título genérico «Comentarios». El menú ⋮ de la cabecera ofrece al docente **Editar** y **Eliminar** el anuncio. Ocúltalo para quienes carezcan de esas acciones y conserva la X para todos. Al eliminar el anuncio, advierte que se borrarán también sus comentarios.
- En Personas, solo quien imparte la clase puede abrir **Ver detalles**. La ficha de estudiante es de solo lectura. Valida sede, sección y subgrupo en el servicio. El menú permite copiar el nombre o el correo del estudiante. El control con el ícono de personas despliega los encargados activos de la sede dentro del mismo modal.
- Solicita el fragmento con `aria-haspopup="dialog"`, `hx-target="#modal-container"` y `hx-swap="innerHTML"`. Abre al montar el contenido recibido. Conserva la pestaña de origen (`origen=tablon` desde el tablón) y el historial de los detalles con `?tarea=` o `?material=`.
- Usa `role="dialog"`, `aria-modal="true"` y `aria-labelledby` con el ID del título de cada diálogo. Usa `cr-publicacion-titulo` en el principal, `cr-revision-titulo` en la revisión y `cr-confirmar-titulo` en la confirmación. Enfoca el primer campo del formulario o la X en el detalle. Tab y Mayús+Tab mantienen el foco dentro del diálogo. Escape cierra primero el menú abierto y después el modal. La X y los botones Cancelar o Cerrar devuelven el foco al control de origen o a la pestaña activa.
- **En Classroom, tocar o hacer clic fuera del diálogo lo mantiene abierto.** Aplica esta regla también a revisiones y confirmaciones superpuestas. Conserva los cambios sin guardar y el desplazamiento. Usa `@mousedown.self.prevent` en el fondo para mantener el foco dentro del modal. Un clic fuera del menú de tres puntos puede cerrar el menú.
- Al guardar una publicación, muestra el progreso y evita envíos duplicados. Actualiza el panel de origen y cierra solo si la respuesta fue exitosa y no incluye `HX-Retarget`. Los errores de negocio usan HTTP 422 y `classroomError` para conservar lo escrito. Al calificar o gestionar entregas, actualiza la fila o el cuerpo dentro del detalle y mantén el modal abierto.
- La lista de entregas muestra **Estudiante**, **Estado**, **Puntos**, **Aporte final**, **Fecha de entrega** y una única acción. La fecha corresponde al envío de cada estudiante. El plazo de la tarea se indica en la cabecera. Muestra «Sin calificar» cuando falte la nota y respeta el cero como nota válida. Omite las columnas de calificación en actividades sin nota.
- **Revisar** carga [el modal de revisión](src/main/resources/templates/classroom/clase/tareas/revision.html) en `#cr-revision-modal`. Muestra allí la respuesta, el visor de adjuntos, los puntos, el aporte calculado y el comentario privado. Solo el docente puede guardar. Supervisión abre **Ver detalle** en modo de consulta. Valida la clase, la sección y el subgrupo en el servicio. Mientras se revisa, la lista permanece inactiva. Al guardar, actualiza la fila y los contadores. Al cerrar, conserva búsqueda y filtros y devuelve el foco al botón de origen o al filtro activo si la fila ya no está visible.
- El visor admite imágenes y PDF. Para entregas DOC, DOCX, PPT y PPTX, `ClassroomPdfService` prepara un PDF con LibreOffice tras confirmar la entrega. El visor solicita `?revision=true` y genera la copia si falta. La descarga normal conserva el original. La copia privada se guarda junto al original y se elimina con él. Las marcas y los puntos usan el ID del adjunto original.
- Ofrece **Modificar entrega** en la tarjeta y en **Tu trabajo** solo para entregas propias en estado `ENTREGADA`. El estudiante puede editar la respuesta, agregar archivos y marcar adjuntos para quitar. Conserva la entrega original hasta que se guarden los cambios. Al guardar, actualiza la fecha de envío y avisa previamente si el plazo ya venció y la entrega quedará marcada como tardía. Las entregas revisadas (`DEVUELTA`) son de solo lectura para el estudiante.

### Chat en tiempo real

El encabezado mantiene un único WebSocket de mismo origen en `/comunicacion/ws` por pestaña visible con acceso a Chat y dirección activa. La identidad procede de la sesión autenticada de Spring Security. El contador de mensajes sin leer se recibe al conectar y tras los envíos y lecturas que pueden cambiarlo. Incluye todas las conversaciones del usuario, independientemente de la paginación. Si el canal falla, el encabezado consulta `/comunicacion/mensajeria/contador` mientras se recupera.

El servidor envía un ping cada 25 segundos y cierra conexiones que llevan más de 75 segundos sin responder. Para detectar avisos perdidos incluso en Inicio, la consulta de la campana cada 20 segundos incluye en la respuesta `X-Mensajeria-Version`, obtenido en memoria. Si la versión difiere y el socket sigue sin actualizarse tras un segundo, el encabezado recupera el contador por HTTP y reconecta el canal. Al volver a una pestaña visible, solo se reproduce el sonido si aumentó el total de mensajes pendientes desde la última actualización y el navegador permite audio.

El módulo Chat se suscribe a esa misma conexión mientras está abierto. Solo el servidor envía avisos, dirigidos a los participantes del hilo después de confirmar la transacción. El canal transmite el tipo de cambio y los identificadores del hilo y del mensaje. Los textos, las fotos, los archivos y las mutaciones siguen en las rutas MVC protegidas de `/comunicacion/mensajeria`.

El cliente agrupa avisos y solicita fragmentos HTMX. En un hilo visible pide los mensajes posteriores al último ID mostrado, actualiza las reacciones por mensaje y aplica las confirmaciones de lectura sin volver a pedir el historial. La bandeja conserva sus filtros. Con el socket activo, el cliente evita procesar dos veces los avisos de envío y reacción que también devuelve el POST.

La bandeja se carga en bloques de 30 conversaciones. La búsqueda y el filtro de no leídos se aplican antes de paginar. Al abrir un hilo, la vista previa conserva el último mensaje. El historial muestra primero los 50 mensajes más recientes. «Cargar mensajes anteriores» usa el ID del primer mensaje visible, conserva la posición de lectura y no emite avisos de lectura.

El HTML inicial y los avisos del socket incluyen una versión por usuario. Al conectar o volver a la pestaña, si la versión coincide se omite la consulta de sincronización. Si cambió o se perdió la secuencia, se vuelven a pedir las páginas cargadas, con un máximo por sincronización de 100 páginas de conversaciones y 1000 mensajes. Las páginas anteriores siguen disponibles bajo demanda. Si el socket falla, el cliente reintenta con espera progresiva y comprueba la versión por HTTP cada 30 segundos. Sin cambios, el servidor responde 204 antes de consultar el historial o la lista.

El despliegue actual usa una instancia de la aplicación. El registro de conexiones reside en esa instancia. Para desplegar varias réplicas hay que distribuir los eventos entre ellas. El proxy de producción debe permitir el cambio de protocolo a WebSocket en `/comunicacion/ws` y conservar el host y el protocolo de origen.

### Avisos

`layout/toast.html` escucha `@notify.window` y se oculta a los 3 segundos. Para usarlo, el `HX-Trigger` dispara `notify` con `{type, message}`.

La mayoría de los módulos disparan un evento propio (`academicoGuardado`, `usuarioError`, `classroomGuardado`, …) y la pantalla lo escucha. Al tocar un módulo, se reutiliza el evento que esa pantalla ya escucha.

### CSS y JavaScript

- Global: `static/css/style.css` y `static/css/componentes.css`, más las variables de `:root` en el shell.
- De una pantalla: un `<style>` dentro de su HTML. El shell, en `htmx:afterSwap`, vuelve a insertar esos `<style>` porque Chrome no aplica los que llegan dentro del HTML de HTMX.
- No se agrega un CSS por página en `static/css/`.
- JS de un tab: dentro del fragmento, en `<script>` o en el `x-data`.
- JS del módulo decorado que Alpine necesita en la carga completa: `layout:fragment="head-extra"`.
- `static/js/componentes.js` se carga con `defer` antes de Alpine. Ahí viven funciones globales que el primer pintado ya referencia (`nubeNexaComponente`, `agendaModulo`). Solo se añade algo ahí cuando el shell lo necesita antes de Alpine.
- `static/js/configuracion/**` es legado de esas pantallas. Se edita el archivo existente; no se crea otro.
- `const` por defecto, `let` si la variable se reasigna. Las funciones que sobreviven a un swap se declaran `function nombre() {}`.

`templates/index.html` deja `htmx.config.defaultSettleDelay = 0` y monta Alpine después de ejecutar los scripts del swap. También destruye el árbol Alpine del HTML que sale. Una vista cuya información cambia en otra pantalla lleva `hx-history="false"`; al volver con Atrás el shell recarga la página (`refreshOnHistoryMiss`).

El catálogo visual está en `/componentes` (`templates/componentes/`). Las clases utilitarias (`d-flex`, `gap-*`, `text-muted`, `text-sm`, `font-medium`) salen de `style.css`.

## 7. Esquema

En dev Hibernate actualiza el esquema (`ddl-auto=update`). En prod solo valida (`ddl-auto=validate`).

No hay Flyway ni Liquibase. Un cambio de tabla o columna lleva un SQL idempotente en `docker/migraciones/AAAA-MM-DD-descripcion.sql`. La cabecera de los archivos existentes dice qué cambia, de qué script depende, que en dev lo crea Hibernate y que en prod hay que aplicarlo con `psql` antes de desplegar. `docker/init/01-seed.sql` solo corre con el volumen de Postgres vacío.

`DataInitializer` (`@Profile("dev")`, `@Order(10)`) siembra roles, instituciones, direcciones, usuarios y estructura académica. Es idempotente. También corren otros seeders de dev (`CicloEducativoSeeder`, `TipoMateriaSeeder`, `TipoAulaSeeder`, `ComponenteEvaluacionSeeder`).

## 8. Nube Nexa

`NubeNodo` es un árbol (`padre` / `hijos`) de tipo `CARPETA` o `ARCHIVO`. La carpeta no crea directorio físico. El archivo se guarda bajo `${ruta.recursos}` (`/home/datos-nexa` en dev y en prod). En Docker ese path es el volumen `datos_nexa_dev` o `datos_nexa_prod`.

Operaciones en `NubeNodoService` y `NubeController` (`/nube-nexa`): crear carpeta, subir, descargar archivo, descargar carpeta en ZIP, previsualizar, renombrar, borrar en cascada, compartir. El breadcrumb recorre `padre` hasta la raíz. La cédula jurídica de la institución participa en la ruta física.

## 9. Cómo se corre

### Dev (`docker compose up`)

| Servicio | Publicación | Notas |
|---|---|---|
| `app` | `localhost:8082` → 8080, debug `5005` | `Dockerfile.dev`, código montado en `/app`, Maven en el volumen `maven_cache` |
| `db` | `localhost:5433` → 5432 | Postgres 15, base `nexa`, usuario `postgres`, clave `1234` |
| `mailpit` | UI `8025`, SMTP `1025` | El contenedor de la app usa `MAIL_HOST=mailpit` |
| `redis` | `6379` | Solo con el perfil de Compose `prod` |

Un `./mvnw` lanzado en el host usa `localhost:5433`. El proceso de dentro del contenedor recibe `SPRING_DATASOURCE_URL=jdbc:postgresql://db:5432/nexa`.

Cuentas de dev (las crea `DataInitializer`):

| Usuario | Clave | Rol |
|---|---|---|
| `admin` | `admin` | ADMIN y SYSTEM_CONFIG, las tres direcciones |
| `director` | `123` | DIRECTOR, Liceo Alpha |
| `carlos.lopez` | `user1234` | DOCENTE |
| `rosa.jimenez` | `user1234` | PADRE |
| `sofia.alpizar` | `user1234` | ESTUDIANTE |

### Prod (`docker-compose.prod.yml`)

La app se construye con `Dockerfile` (no hay `Dockerfile.prod`). Publica `${APP_PORT:-8082}:8080`. Postgres está fuera de Compose (`host.docker.internal`). Redis exige clave. El volumen de archivos es `datos_nexa_prod`.

## 10. Mapa de módulos

La columna “quién” resume `SecurityConfig`. El matcher exacto manda sobre esta tabla. “Shell” es quién responde el `GET` de la página.

| Ruta | Templates | Shell | Quién entra |
|---|---|---|---|
| `/`, `/inicio` | `inicio/` | `MainController` | Autenticado |
| `/contacto` | `contacto/` | `ContactoController` | Admin, director, docente |
| `/estudiantes` | `estudiantes/` | `MenuController` + `EstudiantesController` | Lectura: staff. Escritura: admin, director |
| `/docentes` | `docentes/` | `DocentesController` | Admin, director, docente |
| `/personal` | `personal/` | `MenuController` + `PersonalController` | Admin, director. Solicitudes: también docente |
| `/control-de-acceso` | `control-acceso/` | `VisitaController` | Admin, director |
| `/gestion-academica` | `gestion-academica/` | `MenuController` + asistencia, promedio, historial, componente | Admin, director, docente. Un docente ve sus materias |
| `/rendimiento-academico` | `rendimiento-academico/` | `RendimientoAcademicoController` | Admin, estudiante, padre |
| `/notas` | `notas/` | `MenuController` + `NotasController` | Admin, director, docente |
| `/conducta` | `conducta/` | `ConductaController` | Admin, director, docente |
| `/classroom` | `classroom/` | `ClassroomController` | GET: también padre. Escritura: admin, director, docente, estudiante. La clase se valida en el service |
| `/horario` | `horario/` | `HorarioController` | Admin, director, docente, estudiante, padre |
| `/horario-periferica` | `horario-periferica/` | `HorarioPerifericaController` | Admin, director, docente |
| `/entregas-academicas` | `entregas-academicas/` | `EntregasAcademicasController` | Staff. Mantenimiento: admin, director |
| `/agenda` | `agenda/` | `MenuController` + `AgendaController` | Calendario: todos. Reuniones: staff y padre. Actividad: admin, director. Resto: staff |
| `/comunicacion` | `comunicacion/` | `ComunicacionController` | Todos los roles |
| `/comedor` | `comedor/` | `MenuController` | Todos los roles de la comunidad |
| `/impresiones` | `impresiones/` | `ImpresionesController` | Comunidad. La cola de imprimir: admin, director |
| `/nube-nexa` | `nube/` | `NubeController` | GET: staff, estudiante, padre. Escritura: staff |
| `/oficios` | `oficios/` | `OficioController` | Admin, director |
| `/apelaciones`, `/ampliacion` | `apelaciones/`, `ampliacion/` | `MenuController` | Admin, director, docente |
| `/coordinacion-academica` | `coordinacion-academica/` | `MenuController` | Admin, director. El sidebar lo muestra solo a admin |
| `/archivo-graduados` | `archivo/` | `MenuController` | Admin, director |
| `/archivos` | sin vista: descarga de archivo | `ArchivoController` | Admin, director, docente |
| `/reportes` | `reportes/` | `MenuController` | Admin, director, docente |
| `/mis-cursos` | `curso/` | `CursoController` | Admin, director, docente |
| `/gestion-especial`, `/evaluacion-academica` | su carpeta | `MenuController` | Admin, director, docente. El sidebar los muestra solo a admin |
| `/configuracion-academica`, `/configuracion-institucional`, `/grupos-por-area` | su carpeta | su controller | Admin, director |
| `/configuracion`, `/usuarios`, `/seguridad`, `/direcciones` | su carpeta | su controller | SYSTEM_CONFIG |
| `/configuracion-cuenta` | `configuracion-cuenta/` | `ConfiguracionCuentaController` | SYSTEM_CONFIG |
| `/perfil` | `perfil/` | `PerfilController` | Autenticado |
| `/componentes` | `componentes/` | `ComponentesController` | Admin |
| `/login` | `auth/login.html` | `AuthController` | Público |

`/asistente` es el widget de chat del shell. Su disponibilidad la decide `AsistenteConfiguracionService` y solo se evalúa en la página completa.

## 11. Checklist de un módulo nuevo

1. Entidad en `entity/`, si hay tabla nueva. Repository Spring Data en `repository/`.
2. SQL idempotente en `docker/migraciones/` para prod. En dev, Hibernate aplica el cambio al arrancar.
3. Service con constructor, `@Transactional(rollbackFor = Exception.class)` en la escritura y `readOnly` en la lectura. Filtra por `SESSION_DIRECCION_ID`. Si falta, `DireccionNoSeleccionadaException`.
4. DTO solo en los casos de la sección 2.
5. Controller `@Controller` con `@Autowired`. El `GET` de la página distingue `HX-Request`. Tabs y modales devuelven `:: content` o `:: form-content`.
6. `requestMatchers` en `SecurityConfig` antes de `anyRequest`, con `hasAnyAuthority` y el rol completo.
7. Templates como en la sección 6, copiando una página del mismo tipo (`personal/index.html` si tiene tabs). Título OOB incluido. Revisa las [pautas para evitar interfaces genéricas](#cómo-evitar-patrones-genéricos-de-interfaces-generadas-con-ia). Si hay listados, aplica las [reglas de tablas de datos](#tablas-de-datos).
8. Ítem en `layout/sidebar.html` con `sec:authorize` y `x-show="ve(...)"`, más `hx-push-url="true"`.
9. `./mvnw compile`. No ejecutar pruebas automatizadas (`./mvnw test`) salvo que el usuario las solicite explícitamente.

## 12. Pruebas

**Regla para agentes**: no ejecutar `./mvnw test` ni correr pruebas automatizadas por iniciativa propia; solo hacerlo cuando el usuario lo pida explícitamente. Para validar cambios alcanza con `./mvnw compile`.

Los tests de service usan `@ExtendWith(MockitoExtension.class)` y no levantan Spring ni Postgres.

`ProyectoApplicationTests`, `EntregasAcademicasFlujoTest` y `TareaDetalleFlujoTest` son `@SpringBootTest`. Necesitan el Postgres de dev en `localhost:5433`. En ese arranque corre `DataInitializer` contra esa base. `./mvnw test` ejecuta ambos grupos. El plugin hace fork de la JVM de test.
