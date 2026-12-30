/**
 * EstudiaFácil — Sistema de Diseño & Componentes UI
 * Script de interactividad para la visualización y pruebas de componentes.
 * Compatible con navegación HTMX: se inicializa en DOMContentLoaded y htmx:afterSettle.
 */

// El navegador necesita un gesto del usuario para habilitar el audio de esta página.
const sonidoAvisos = (() => {
    let audio;
    function activar() {
        const Contexto = window.AudioContext || window.webkitAudioContext;
        if (!Contexto || audio?.state === 'running') return;
        try {
            audio ??= new Contexto();
            if (audio.state !== 'running') audio.resume().catch(() => {});
        } catch {
            // El contador y la campana siguen disponibles si el navegador bloquea el audio.
        }
    }

    function sonar() {
        if (document.hidden || audio?.state !== 'running') return;
        const inicio = audio.currentTime;
        const tono = audio.createOscillator();
        const volumen = audio.createGain();
        tono.frequency.setValueAtTime(660, inicio);
        tono.frequency.setValueAtTime(880, inicio + 0.11);
        volumen.gain.setValueAtTime(0, inicio);
        volumen.gain.linearRampToValueAtTime(0.07, inicio + 0.015);
        volumen.gain.exponentialRampToValueAtTime(0.001, inicio + 0.11);
        volumen.gain.linearRampToValueAtTime(0.055, inicio + 0.125);
        volumen.gain.exponentialRampToValueAtTime(0.0001, inicio + 0.42);
        tono.connect(volumen).connect(audio.destination);
        tono.start(inicio);
        tono.stop(inicio + 0.43);
    }
    return { activar, sonar };
})();

function campanaCabecera() {
    let ultimo;
    return {
        open: false,
        registrarAviso(valor) {
            // La primera carga fija la referencia. Leer o quitar avisos no debe bajarla.
            const id = BigInt(valor);
            if (ultimo !== undefined && id <= ultimo) return;
            if (ultimo !== undefined) sonidoAvisos.sonar();
            ultimo = id;
        }
    };
}

// El encabezado persiste entre navegaciones HTMX. El chat se suscribe solo mientras está montado.
const canalMensajeria = { estado: 'esperando', version: null };

function mensajesCabecera() {
    let enlace, socket, reintento, respaldo, versionTotal, versionRespaldo, totalAnterior;
    let demora = 1000;
    const eventos = new AbortController();
    const opciones = { signal: eventos.signal };

    function publicar(aviso = null) {
        document.dispatchEvent(new CustomEvent('msSocket', { detail: aviso }));
    }

    function registrarTotal(total, avisar) {
        const actual = Number(total);
        const movil = document.getElementById('nx-chat-contador');
        if (movil) {
            movil.hidden = actual === 0;
            movil.textContent = actual > 99 ? '99+' : String(actual);
            movil.setAttribute('aria-label', actual + ' sin leer');
        }
        if (avisar && totalAnterior !== undefined && actual > totalAnterior) sonidoAvisos.sonar();
        totalAnterior = actual;
    }

    function mostrarTotal(version, total, avisar = false) {
        // Los envíos de dos transacciones pueden llegar en orden inverso.
        if (total == null || (versionTotal && BigInt(version) < BigInt(versionTotal))) return;
        versionTotal = version;
        registrarTotal(total, avisar);
        const contador = enlace.querySelector('#ms-contador');
        contador.dataset.total = total;
        const etiqueta = total + ' sin leer';
        contador.textContent = Number(total) > 99 ? '99+' : total;
        contador.setAttribute('aria-label', etiqueta);
        contador.hidden = Number(total) === 0;
    }

    function recibir(evento) {
        if (document.hidden) return;
        const [tipo, marca, cantidad, version, total] = evento.data.split(':');
        if (tipo === 'LISTO') {
            clearTimeout(reintento);
            clearInterval(respaldo);
            respaldo = null;
            versionRespaldo = null;
            demora = 1000;
            canalMensajeria.estado = 'conectado';
            if (!canalMensajeria.version || BigInt(marca) > BigInt(canalMensajeria.version)) {
                canalMensajeria.version = marca;
            }
            // La primera conexión fija la referencia. Al volver, avisar si hubo nuevos mensajes.
            mostrarTotal(marca, cantidad, true);
            publicar();
            return;
        }
        if (!canalMensajeria.version || BigInt(version) > BigInt(canalMensajeria.version)) {
            canalMensajeria.version = version;
        }
        // El servidor avisa también al remitente. Solo suena si aumentan los pendientes.
        mostrarTotal(version, total, tipo === 'MENSAJE');
        publicar(evento.data);
    }

    function comprobar() {
        if (document.hidden) return;
        htmx.trigger(enlace.querySelector('#ms-contador'), 'msRespaldo');
        publicar();
    }

    function soltarSocket() {
        if (!socket) return;
        socket.onmessage = socket.onclose = null;
        socket.close();
        socket = null;
    }

    function reconectar() {
        clearTimeout(reintento);
        soltarSocket();
        if (document.hidden || !enlace.isConnected) return;
        if (!respaldo) {
            canalMensajeria.estado = 'respaldo';
            comprobar();
            respaldo = setInterval(comprobar, 30000);
        }
        reintento = setTimeout(conectar, demora + Math.random() * 500);
        demora = Math.min(30000, demora * 2);
    }

    function conectar() {
        if (document.hidden || socket || !enlace.isConnected) return;
        clearTimeout(reintento);
        const url = new URL(enlace.dataset.ws, location.href);
        url.protocol = location.protocol === 'https:' ? 'wss:' : 'ws:';
        try {
            socket = new WebSocket(url);
        } catch {
            reconectar();
            return;
        }
        canalMensajeria.version = null;
        versionTotal = null;
        socket.onmessage = recibir;
        socket.onclose = reconectar;
        // Si nunca llega LISTO, iniciar el respaldo aunque el navegador no notifique el cierre.
        reintento = setTimeout(reconectar, 12000);
    }

    function desconectar() {
        clearTimeout(reintento);
        clearInterval(respaldo);
        respaldo = null;
        soltarSocket();
        canalMensajeria.estado = 'esperando';
        publicar();
    }

    function comprobarCanal(evento) {
        const { target, xhr } = evento.detail;
        if (target?.id !== 'notification-dot' || canalMensajeria.estado !== 'conectado') return;
        const canal = socket;
        const version = canalMensajeria.version;
        xhr.addEventListener('load', () => {
            const actual = xhr.getResponseHeader('X-Mensajeria-Version');
            if (!actual || actual === version || canal !== socket) return;
            // El aviso puede estar viajando mientras llega la respuesta HTTP.
            setTimeout(() => {
                if (canal === socket && canalMensajeria.version === version) reconectar();
            }, 1000);
        }, { once: true, signal: eventos.signal });
    }

    return {
        abierta: false,
        cargando: false,
        errorCarga: false,
        cargarRecientes() {
            this.cargando = true;
            this.errorCarga = false;
            htmx.trigger(this.$refs.recientes, 'msRecientes');
        },
        actualizarRecientes() {
            if (!this.abierta || document.hidden || this.$refs.recientes.contains(document.activeElement)) return;
            htmx.trigger(this.$refs.recientes, 'msRecientes');
        },
        init() {
            enlace = this.$el;
            // La cabecera permanece montada al cambiar de módulo.
            document.addEventListener('htmx:beforeHistorySave', () => {
                this.abierta = false;
                this.$refs.recientes.replaceChildren();
            }, opciones);
            document.addEventListener('msSocket', e => {
                if (e.detail?.startsWith('REACCION:') || canalMensajeria.estado !== 'conectado') return;
                this.actualizarRecientes();
            }, opciones);
            enlace.addEventListener('htmx:afterSwap', e => {
                if (e.target.id !== 'ms-contador') return;
                registrarTotal(e.target.dataset.total, true);
                this.actualizarRecientes();
            }, opciones);
            document.addEventListener('visibilitychange', () => document.hidden ? desconectar() : conectar(), opciones);
            document.addEventListener('htmx:beforeRequest', comprobarCanal, opciones);
            window.addEventListener('pagehide', desconectar, opciones);
            window.addEventListener('pageshow', conectar, opciones);
            window.addEventListener('offline', desconectar, opciones);
            window.addEventListener('online', conectar, opciones);
            enlace.addEventListener('htmx:configRequest', e => {
                if (e.detail.target.id === 'ms-contador' && versionRespaldo) {
                    e.detail.parameters.version = versionRespaldo;
                }
            }, opciones);
            enlace.addEventListener('htmx:beforeSwap', e => {
                if (e.detail.target.id !== 'ms-contador') return;
                if (canalMensajeria.estado !== 'respaldo') {
                    e.detail.shouldSwap = false;
                } else if (e.detail.xhr.status === 200) {
                    versionRespaldo = e.detail.xhr.getResponseHeader('X-Mensajeria-Version');
                }
            }, opciones);
            conectar();
        },
        destroy() {
            eventos.abort();
            desconectar();
        }
    };
}

function initComponentes() {
    if (!document.querySelector('.comp-section')) return;

    initColorSwatches();
    initCopyCodeButtons();
    initToggleCodeButtons();
    initProgressBar();
    initAlertInteractions();
    initInteractiveModal();
    initDestructiveModal();
    initTabs();
    initToggleSwitch();
    initStepIndicator();
    initTableFilter();
    initScrollSpy();
    initToastDemoSpawner();
}

// ── Paleta de colores ──
function initColorSwatches() {
    document.querySelectorAll('.color-swatch:not([data-initialized])').forEach(function (swatch) {
        swatch.setAttribute('data-initialized', 'true');
        swatch.style.cursor = 'pointer';
        swatch.addEventListener('click', function () {
            var hexEl = swatch.querySelector('.hex');
            if (hexEl) {
                copyToClipboard(hexEl.textContent, 'Color ' + hexEl.textContent + ' copiado al portapapeles');
            }
        });
    });
}

// ── Copiado de código ──
function initCopyCodeButtons() {
    document.querySelectorAll('.btn-copy-code:not([data-initialized])').forEach(function (btn) {
        btn.setAttribute('data-initialized', 'true');
        btn.addEventListener('click', function () {
            var targetId = btn.getAttribute('data-target');
            var codeElement = document.getElementById(targetId);
            if (codeElement) {
                var codeText = codeElement.textContent || codeElement.innerText;
                copyToClipboard(codeText, 'Código del componente copiado');
            }
        });
    });
}

// ── Mostrar/ocultar código ──
function initToggleCodeButtons() {
    document.querySelectorAll('.btn-toggle-code:not([data-initialized])').forEach(function (btn) {
        btn.setAttribute('data-initialized', 'true');
        btn.addEventListener('click', function () {
            var targetId = btn.getAttribute('data-target');
            var codeContainer = document.getElementById(targetId + '-container');
            if (codeContainer) {
                if (codeContainer.style.display === 'none' || !codeContainer.style.display) {
                    codeContainer.style.display = 'block';
                    btn.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="margin-right: 4px;"><polyline points="18 15 12 9 6 15"/></svg> Ocultar Código';
                } else {
                    codeContainer.style.display = 'none';
                    btn.innerHTML = '<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" style="margin-right: 4px;"><polyline points="6 9 12 15 18 9"/></svg> Ver Código';
                }
            }
        });
    });
}

// ── Barra de progreso demo ──
function initProgressBar() {
    var progressFill = document.querySelector('.progress-bar-fill');
    var progressText = document.querySelector('.progress-bar-track + p');
    var btnDecrease = document.getElementById('btn-decrease-progress');
    var btnIncrease = document.getElementById('btn-increase-progress');

    if (!progressFill || !btnDecrease || !btnIncrease) return;
    if (btnDecrease.hasAttribute('data-initialized')) return;

    btnDecrease.setAttribute('data-initialized', 'true');
    btnIncrease.setAttribute('data-initialized', 'true');

    var currentProgress = 68;
    function updateProgress(value) {
        currentProgress = Math.max(0, Math.min(100, currentProgress + value));
        progressFill.style.width = currentProgress + '%';
        if (progressText) {
            progressText.textContent = currentProgress + '% completado';
        }
    }

    btnDecrease.addEventListener('click', function () { updateProgress(-10); });
    btnIncrease.addEventListener('click', function () { updateProgress(10); });
}

// ── Interacciones de alerta ──
function initAlertInteractions() {
    document.querySelectorAll('.alert-demo:not([data-initialized])').forEach(function (alert) {
        alert.setAttribute('data-initialized', 'true');
        alert.style.cursor = 'pointer';
        alert.addEventListener('click', function () {
            var message = alert.textContent.trim();
            showNotification(message);
        });
    });
}

// ── Modal interactivo estándar ──
function initInteractiveModal() {
    var modalTrigger = document.getElementById('btn-trigger-modal');
    var interactiveModal = document.getElementById('interactive-modal');
    if (!modalTrigger || !interactiveModal) return;
    if (modalTrigger.hasAttribute('data-initialized')) return;

    modalTrigger.setAttribute('data-initialized', 'true');

    modalTrigger.addEventListener('click', function () {
        interactiveModal.style.display = 'flex';
        document.body.style.overflow = 'hidden';
    });

    var closeButtons = interactiveModal.querySelectorAll('.close-btn, .btn-secondary, .modal-backdrop');
    closeButtons.forEach(function (btn) {
        btn.addEventListener('click', function (e) {
            if (btn.classList.contains('modal-backdrop') && e.target !== btn) return;
            interactiveModal.style.display = 'none';
            document.body.style.overflow = '';
        });
    });

    var modalForm = interactiveModal.querySelector('form');
    if (modalForm) {
        modalForm.addEventListener('submit', function (e) {
            e.preventDefault();
            interactiveModal.style.display = 'none';
            document.body.style.overflow = '';
            showNotification('Usuario guardado correctamente (Simulación)');
        });
    }
}

// ── Modal de confirmación destructiva ──
function initDestructiveModal() {
    var trigger = document.getElementById('btn-trigger-confirm');
    var modal = document.getElementById('destructive-modal');
    if (!trigger || !modal) return;
    if (trigger.hasAttribute('data-initialized')) return;

    trigger.setAttribute('data-initialized', 'true');

    trigger.addEventListener('click', function () {
        modal.style.display = 'flex';
        document.body.style.overflow = 'hidden';
    });

    var closeButtons = modal.querySelectorAll('.close-btn, .btn-secondary, .modal-backdrop, .btn-destructive');
    closeButtons.forEach(function (btn) {
        btn.addEventListener('click', function (e) {
            if (btn.classList.contains('modal-backdrop') && e.target !== btn) return;
            modal.style.display = 'none';
            document.body.style.overflow = '';
            if (btn.classList.contains('btn-destructive')) {
                showNotification('Elemento eliminado permanentemente');
            }
        });
    });
}

// ── Pestañas (Tabs) interactivos ──
function initTabs() {
    var tabDemoContainers = document.querySelectorAll('.tab-demo-container:not([data-initialized])');
    tabDemoContainers.forEach(function (container) {
        container.setAttribute('data-initialized', 'true');
        var tabButtons = container.querySelectorAll('.tab-demo-btn');
        var tabContents = container.querySelectorAll('.tab-demo-content');

        tabButtons.forEach(function (btn, index) {
            btn.addEventListener('click', function () {
                tabButtons.forEach(function (b) { b.classList.remove('active'); });
                tabContents.forEach(function (c) { c.style.display = 'none'; });

                btn.classList.add('active');
                if (tabContents[index]) {
                    tabContents[index].style.display = 'block';
                }
            });
        });
    });
}

// ── Toggle Switch interaction ──
function initToggleSwitch() {
    var toggleInput = document.querySelector('.toggle-switch input');
    if (!toggleInput) return;
    if (toggleInput.hasAttribute('data-initialized')) return;

    toggleInput.setAttribute('data-initialized', 'true');
    toggleInput.addEventListener('change', function () {
        var state = toggleInput.checked ? 'activado' : 'desactivado';
        showNotification('Switch de estado ' + state);
    });
}

// ── Wizard (Indicador de Pasos) ──
function initStepIndicator() {
    var steps = document.querySelectorAll('.step-node');
    var progress = document.querySelector('.step-indicator-progress');
    if (steps.length === 0 || !progress) return;
    if (steps[0].hasAttribute('data-initialized')) return;

    steps.forEach(function (step, idx) {
        step.setAttribute('data-initialized', 'true');
        step.addEventListener('click', function () {
            updateSteps(idx);
        });
    });

    function updateSteps(activeIndex) {
        steps.forEach(function (step, idx) {
            if (idx < activeIndex) {
                step.classList.add('completed');
                step.classList.remove('active');
            } else if (idx === activeIndex) {
                step.classList.remove('completed');
                step.classList.add('active');
            } else {
                step.classList.remove('completed');
                step.classList.remove('active');
            }
        });

        var pct = (activeIndex / (steps.length - 1)) * 100;
        progress.style.width = pct + '%';
    }
}

// ── Filtro en Tiempo Real para Tablas ──
function initTableFilter() {
    var filterInput = document.getElementById('table-demo-search');
    var tableRows = document.querySelectorAll('.comp-table tbody tr');
    if (!filterInput || tableRows.length === 0) return;
    if (filterInput.hasAttribute('data-initialized')) return;

    filterInput.setAttribute('data-initialized', 'true');
    filterInput.addEventListener('input', function () {
        var query = filterInput.value.toLowerCase().trim();
        tableRows.forEach(function (row) {
            var text = row.innerText.toLowerCase();
            if (text.indexOf(query) > -1) {
                row.style.display = '';
            } else {
                row.style.display = 'none';
            }
        });
    });
}

// ── Scroll Spy para Menú de Navegación Lateral ──
function initScrollSpy() {
    var links = document.querySelectorAll('.comp-nav-link');
    var sections = document.querySelectorAll('.comp-section');
    if (links.length === 0 || sections.length === 0) return;

    window.addEventListener('scroll', function () {
        var scrollPosition = window.scrollY + 120;
        sections.forEach(function (section) {
            var top = section.offsetTop;
            var height = section.offsetHeight;
            var id = section.getAttribute('id');

            if (scrollPosition >= top && scrollPosition < top + height) {
                links.forEach(function (link) {
                    link.classList.remove('active');
                    if (link.getAttribute('href') === '#' + id) {
                        link.classList.add('active');
                    }
                });
            }
        });
    });
}

// ── Demostración de Toasts Semánticos ──
function initToastDemoSpawner() {
    var triggers = document.querySelectorAll('.btn-toast-trigger:not([data-initialized])');
    var container = document.getElementById('toast-preview-container');
    if (triggers.length === 0 || !container) return;

    triggers.forEach(function (btn) {
        btn.setAttribute('data-initialized', 'true');
        btn.addEventListener('click', function () {
            var type = btn.getAttribute('data-type');
            var msg = btn.getAttribute('data-msg');
            spawnToast(msg, type);
        });
    });

    function spawnToast(message, type) {
        var toast = document.createElement('div');
        toast.className = 'toast-notification ' + type;

        var iconSvg = '';
        if (type === 'success') {
            iconSvg = '<svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--success)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M22 11.08V12a10 10 0 1 1-5.93-9.14"/><polyline points="22 4 12 14.01 9 11.01"/></svg>';
        } else if (type === 'error') {
            iconSvg = '<svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--error)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>';
        } else if (type === 'warning') {
            iconSvg = '<svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--warm)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z"/><line x1="12" y1="9" x2="12" y2="13"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>';
        } else {
            iconSvg = '<svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="var(--accent)" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="10"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>';
        }

        toast.innerHTML = iconSvg + '<span>' + message + '</span><button class="toast-close">&times;</button>';
        container.appendChild(toast);

        toast.querySelector('.toast-close').addEventListener('click', function () {
            toast.remove();
        });

        setTimeout(function () {
            toast.style.animation = 'slideDown 0.25s ease-out reverse';
            setTimeout(function () {
                toast.remove();
            }, 230);
        }, 4000);
    }
}

// ── Utilitarias ──
function copyToClipboard(text, successMessage) {
    navigator.clipboard.writeText(text).then(function () {
        showNotification(successMessage);
    }).catch(function () {
        var textarea = document.createElement('textarea');
        textarea.value = text;
        textarea.style.position = 'fixed';
        document.body.appendChild(textarea);
        textarea.select();
        try {
            document.execCommand('copy');
            showNotification(successMessage);
        } catch (err) {
            // silent
        }
        document.body.removeChild(textarea);
    });
}

function showNotification(message, type) {
    var event = new CustomEvent('notify', { detail: { message: message, type: type || 'success' } });
    window.dispatchEvent(event);
}

// ── Registro de inicializadores ──
if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initComponentes);
} else {
    initComponentes();
}

document.addEventListener('htmx:afterSettle', initComponentes);

// Agenda mantiene la barra y la página cuando HTMX sustituye las filas.
function listadoAgenda(contenedor) {
    const barra = contenedor.querySelector('.ag-bar, .filters-bar');
    const remoto = barra.matches('form[hx-get]');
    const parametros = new URLSearchParams(location.search);
    const plan = barra.querySelector('select[data-plan]');
    const estado = barra.querySelector('[data-estado]');
    let pagina = 1;
    let tabla, filas, vacia, sinCoincidencias;
    const pie = document.querySelector('#ag-paginacion').content.firstElementChild.cloneNode(true);
    const tamano = pie.querySelector('select');
    const nav = pie.querySelector('.ag-paginas');
    const nombre = contenedor.dataset.agLista;
    pie.querySelector('nav').setAttribute('aria-label', 'Páginas de ' + nombre);
    if (!remoto) barra.prepend(document.querySelector('#ag-busqueda').content.cloneNode(true));
    const campo = barra.querySelector('[data-campo]');
    const busqueda = barra.querySelector('input[type=search]');
    const limpiar = document.createElement('button');
    limpiar.type = 'button';
    limpiar.className = 'ag-link';
    limpiar.textContent = 'Limpiar filtros';
    barra.insertBefore(limpiar, barra.querySelector('.btn-primary'));

    function seleccionar(select, valor) {
        if (select && [...select.options].some(o => o.value === valor)) select.value = valor;
    }
    if (plan) seleccionar(plan, parametros.get('plan'));

    const normalizar = valor => valor.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();
    function render() {
        const texto = normalizar(busqueda.value);
        const filtros = [...barra.querySelectorAll('select')].some(s => s.value && s !== campo) || !!texto;
        limpiar.hidden = !filtros && !campo?.value;
        const visibles = filas.filter(f => {
            const d = f.elemento.dataset;
            return (!plan?.value || d.plan === plan.value)
                && (!estado?.value || d.estado === estado.value) &&
                (remoto || !texto || (campo.value ? f.celdas[Number(campo.value)] : f.todo).includes(texto));
        });
        const total = visibles.length;
        const limite = Number(tamano.value);
        const paginas = Math.ceil(total / limite);
        pagina = Math.max(1, Math.min(pagina, paginas));
        const inicio = (pagina - 1) * limite;
        const mostrar = new Set(visibles.slice(inicio, inicio + limite));
        for (const fila of filas) fila.elemento.hidden = !mostrar.has(fila);
        if (vacia) vacia.hidden = !!total || !!filtros;
        sinCoincidencias.hidden = !!total || (!filtros && !!vacia);
        pie.hidden = !total;
        if (!total) return;
        pie.querySelector('[role=status]').textContent = 'Mostrando ' + (inicio + 1) + '–' +
            Math.min(inicio + limite, total) + ' de ' + total + ' ' + nombre;
        nav.replaceChildren();
        function boton(etiqueta, numero, deshabilitado, titulo) {
            const b = document.createElement('button');
            b.type = 'button';
            b.className = 'pagination-item';
            b.textContent = etiqueta;
            b.disabled = deshabilitado;
            b.setAttribute('aria-label', titulo || 'Página ' + numero);
            if (!titulo && numero === pagina) {
                b.classList.add('active');
                b.setAttribute('aria-current', 'page');
            }
            b.onclick = () => {
                pagina = numero;
                render();
                nav.querySelector('[aria-current]')?.focus({preventScroll:true});
            };
            nav.append(b);
        }
        if (paginas < 2) return;
        boton('‹', pagina - 1, pagina === 1, 'Anterior');
        let anterior = 0;
        for (let i = 1; i <= paginas; i++) {
            if (paginas > 7 && i !== 1 && i !== paginas && Math.abs(i - pagina) > 1) continue;
            if (i > anterior + 1) {
                const separador = document.createElement('span');
                separador.textContent = '…';
                separador.setAttribute('aria-hidden', 'true');
                nav.append(separador);
            }
            boton(i, i, false);
            anterior = i;
        }
        boton('›', pagina + 1, pagina === paginas, 'Siguiente');
    }

    function filtrar() {
        pagina = 1;
        if (plan) {
            const url = new URL(location.href);
            if (plan.value) url.searchParams.set('plan', plan.value);
            else url.searchParams.delete('plan');
            url.searchParams.delete('miembro');
            history.replaceState(history.state, '', url);
        }
        render();
    }
    tamano.onchange = () => { pagina = 1; render(); };
    barra.addEventListener('input', e => {
        if (e.target === busqueda && !remoto) filtrar();
    });
    barra.addEventListener('change', e => {
        if (e.target === campo) busqueda.placeholder = campo.value
            ? 'Buscar por ' + campo.selectedOptions[0].text.toLowerCase() : 'Buscar en todas las columnas';
        if (remoto) pagina = 1;
        else filtrar();
    });
    if (remoto) barra.addEventListener('input', () => { pagina = 1; limpiar.hidden = false; });
    limpiar.onclick = () => {
        barra.querySelectorAll('select, input[type=search]').forEach(el => { el.value = ''; });
        if (remoto) barra.requestSubmit();
        else {
            busqueda.placeholder = 'Buscar en todas las columnas';
            filtrar();
        }
        busqueda.focus();
    };
    return () => {
        const nueva = contenedor.querySelector('table');
        if (!nueva || nueva === tabla) return;
        tabla = nueva;
        const columnas = [...tabla.tHead.rows[0].cells];
        if (campo && campo.options.length === 1) columnas.forEach((th, i) => {
            if (!th.hasAttribute('data-acciones')) campo.add(new Option(th.textContent.trim(), String(i)));
        });
        const cuerpo = tabla.tBodies[0];
        vacia = cuerpo.querySelector('td.table-empty')?.parentElement;
        filas = [...cuerpo.rows].filter(tr => tr !== vacia).map(elemento => {
            const celdas = [...elemento.cells].map(td => normalizar(td.dataset.texto ?? td.textContent));
            return {elemento, celdas, todo: celdas.join(' ')};
        });
        sinCoincidencias = cuerpo.insertRow();
        const celda = sinCoincidencias.insertCell();
        celda.colSpan = columnas.length;
        celda.className = 'table-empty';
        celda.textContent = 'No se encontraron coincidencias con los filtros aplicados.';
        tabla.closest('.table-container').after(pie);
        render();
    };
}

function nexaVistaCompacta() {
    const rango = getComputedStyle(document.documentElement).getPropertyValue('--nexa-breakpoint').trim();
    return rango === 'mobile' || rango === 'tablet';
}

// En una cuadrícula se difieren solo los GET iniciales de paneles marcados.
// Los formularios y las solicitudes de actualización mantienen sus disparadores.
document.addEventListener('htmx:beforeRequest', e => {
    const panel = e.detail.elt;
    if (!panel?.hasAttribute('data-nx-carga') || !nexaVistaCompacta()) return;
    const tipo = e.detail.requestConfig.triggeringEvent?.type;
    if (tipo && tipo !== 'load') return;
    panel.dataset.nxPendiente = '';
    e.preventDefault();
});

// Adapta las pestañas que ya tienen un controlador Alpine o un destino HTMX
// propio. Los botones renderizados por Thymeleaf son la fuente de permisos.
function selectorSecciones() {
    const trazos = {
        personas: 'M13 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM2 20v-1a5 5 0 0 1 5-5h4a5 5 0 0 1 5 5v1M17 4a4 4 0 0 1 0 8m1 2a5 5 0 0 1 4 5v1',
        usuario: 'M16 8a4 4 0 1 1-8 0 4 4 0 1 1 8 0ZM4 21v-2a5 5 0 0 1 5-5h6a5 5 0 0 1 5 5v2',
        estudiante: 'M2 9l10-5 10 5-10 5zM6 11v6q6 5 12 0v-6m4-2v8',
        familia: 'M8 7a3 3 0 1 1-6 0 3 3 0 1 1 6 0Zm14 0a3 3 0 1 1-6 0 3 3 0 1 1 6 0ZM1 18v-3q0-3 5-3m12 0q5 0 5 3v3M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0ZM7 21q0-4 5-4t5 4',
        apoyo: 'M12 21 4 13C-2 7 6 0 12 7c6-7 14 0 8 6zM9 12h6m-3-3v6',
        reloj: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0ZM12 6v6l4 2',
        calendario: 'M3 5h18v16H3zM7 3v4m10-4v4M3 10h18M7 14h1m4 0h1m4 0h.1M7 17h1m4 0h1',
        lista: 'M9 5H5v16h14V5h-4M9 3h6v4H9zM8 14l3 3 5-6',
        premio: 'M19 9a7 7 0 1 1-14 0 7 7 0 1 1 14 0ZM8 15l-1 7 5-3 5 3-1-7M9 9l2 2 4-4',
        balanza: 'M12 2v19m-5 0h10M3 6l18-2M5 6l-4 8h8zm14-2-4 8h8zM1 14q4 5 8 0m6-2q4 5 8 0',
        carta: 'M2 5h20v14H2zM2 6l10 7L22 6',
        libreta: 'M5 3h15v18H5zM3 7h4m-4 5h4m-4 5h4M11 8h5m-5 4h4',
        carpeta: 'M2 6q0-2 2-2h5l3 3h8q2 0 2 2v9q0 2-2 2H4q-2 0-2-2zM2 10h20',
        maletin: 'M3 7h18v13H3zM9 7V4h6v3M3 12q9 4 18 0M12 13v3',
        buscar: 'M18 10a8 8 0 1 1-16 0 8 8 0 1 1 16 0Zm-2 6 6 6M6 10l3 3 5-6',
        editar: 'M13 5H3v16h16V11M17 3l4 4-10 10H7v-4zM15 5l4 4',
        mochila: 'M5 20V10a7 7 0 0 1 14 0v10q0 1-1 1H6q-1 0-1-1ZM8 21v-8h8v8M10 8h4M3 13v5m18-5v5',
        aviso: 'M3 10l16-6v14L3 13zM6 14l2 6h3l-2-6M22 9v4',
        documento: 'M5 3h10l4 4v14H5zM14 3v5h5M9 12h6m-6 4h4',
        recuperar: 'M3 10a9 9 0 1 1 2 8M3 4v6h6m0 2 3 3 5-6',
        edificio: 'M2 9l10-6 10 6H2Zm3 3v6m5-6v6m4-6v6m5-6v6M2 21h20',
        grafico: 'M3 3v18h18M8 16v-5m5 5V5m5 11V8',
        traslado: 'M3 7h17l-4-4m4 4-4 4m5 6H4l4 4m-4-4 4-4',
        ajustes: 'M3 6h5m4 0h9M3 12h11m4 0h3M3 18h3m4 0h11M8 4h4v4H8zM14 10h4v4h-4zM6 16h4v4H6z',
        importar: 'M3 15v6h18v-6M12 3v13m-5-5 5 5 5-5',
        ruta: 'M7 5a2 2 0 1 1-4 0 2 2 0 1 1 4 0ZM7 5h10a3.5 3.5 0 0 1 0 7H7a3.5 3.5 0 0 0 0 7h10m4 0a2 2 0 1 1-4 0 2 2 0 1 1 4 0Z',
        mapa: 'M2 6l7-3 6 3 7-3v15l-7 3-6-3-7 3zM9 3v15m6-12v15',
        niveles: 'M2 7l10-5 10 5-10 5zM2 12l10 5 10-5M2 17l10 5 10-5',
        nube: 'M6 19a5 5 0 0 1-1-10 7 7 0 0 1 14 1 4.5 4.5 0 0 1-1 9z',
        chat: 'M21 12a9 9 0 0 1-13 8l-6 2 2-6a9 9 0 1 1 17-4ZM8 12h.1m4 0h.1m4 0h.1',
        asistente: 'M4 7h16v13H4zM12 3v4m-4 5v2m8-2v2M1 11v5m22-5v5M10 17h4',
        escudo: 'M12 2l9 4v5q0 7-9 11-9-4-9-11V6zM8 12l3 3 5-6'
    };
    const eventos = new AbortController();
    const {signal} = eventos;
    let raiz, ruta, actual;
    const solicitudes = new Map();
    const fallos = new Map();
    const claveUrl = () => {
        const clave = new URLSearchParams(location.search).get('tab')?.trim();
        return ruta === '/estudiantes' && clave === 'prematricula' ? 'matricula' : clave;
    };
    const cargar = clave => {
        for (const panel of raiz.querySelectorAll('[data-nx-pendiente]')) {
            if (clave && panel.dataset.nxCarga !== clave) continue;
            delete panel.dataset.nxPendiente;
            panel.removeAttribute('data-nx-carga');
            htmx.trigger(panel, 'nx-cargar');
        }
    };
    return {
        opciones: [], tituloSeccion: '', cargando: false, errorCarga: false,
        actualizarEstado() {
            this.cargando = solicitudes.has(actual?.clave);
            this.errorCarga = fallos.has(actual?.clave);
        },
        init() {
            const selector = this.$el;
            raiz = selector.parentElement;
            ruta = location.pathname;
            const tabs = selector.nextElementSibling;
            const detalles = raiz.dataset.nxDetalle?.split(' ') || [];
            const iniciar = (cambioDeAncho = false) => {
                if (signal.aborted) return;
                if (!nexaVistaCompacta()) {
                    this.opciones = [];
                    cargar();
                    if (cambioDeAncho) this.$dispatch('nx-escritorio');
                    return;
                }
                const base = new URL(location.href);
                const conDetalle = detalles.some(nombre => base.searchParams.has(nombre));
                detalles.forEach(nombre => base.searchParams.delete(nombre));
                this.opciones = [...tabs.querySelectorAll('[data-nx-icono]')].map(boton => {
                    const clave = boton.dataset.nxTab || boton.dataset.tab;
                    const url = new URL(base);
                    url.searchParams.set('tab', clave);
                    const etiqueta = boton.querySelector('.item-title') || boton;
                    const nombre = etiqueta.textContent.replace(/^[^\p{L}\p{N}]+/u, '').trim();
                    return {clave, nombre, boton, url:url.href, trazo:trazos[boton.dataset.nxIcono]};
                });
                // Al girar la pantalla, el panel visible ya está montado. Repetir
                // el clic descartaría sus filtros y cualquier edición en curso.
                const clave = cambioDeAncho ? this.activeTab : (conDetalle ? raiz.dataset.tabInicial : claveUrl());
                const inicial = this.opciones.find(o => o.clave === clave);
                if (!inicial) return this.menu();
                if (!cambioDeAncho) return this.abrir(inicial, false);
                actual = inicial;
                this.tituloSeccion = inicial.nombre;
                this.actualizarEstado();
                if (claveUrl() && claveUrl() !== clave) history.replaceState(history.state, '', inicial.url);
            };
            raiz.addEventListener('htmx:beforeRequest', e => {
                const {elt, target, xhr, requestConfig} = e.detail;
                if (!nexaVistaCompacta() || !actual || requestConfig.verb !== 'get') return;
                const clave = actual.clave;
                if (elt !== actual.boton && requestConfig.triggeringEvent?.type !== 'nx-cargar'
                    && elt !== fallos.get(clave)?.elt) return;
                // Personal y Entregas comparten destino. Otros módulos pueden
                // terminar de cargar un panel oculto sin afectar al visible.
                if (target.hasAttribute('data-nx-pendiente')) {
                    delete target.dataset.nxPendiente;
                    delete target.dataset.nxCarga;
                }
                for (const [id, anterior] of solicitudes) {
                    if (anterior.target !== target) continue;
                    solicitudes.delete(id);
                    anterior.xhr.abort();
                }
                solicitudes.set(clave, {xhr, target});
                fallos.delete(clave);
                this.actualizarEstado();
                xhr.addEventListener('loadend', () => {
                    if (signal.aborted || solicitudes.get(clave)?.xhr !== xhr) return;
                    solicitudes.delete(clave);
                    if (!xhr.status || xhr.status >= 400) fallos.set(clave, {elt, target, url:requestConfig.path});
                    this.actualizarEstado();
                }, {once:true});
            }, {signal});
            this.$nextTick(() => iniciar());
            matchMedia('(width < 1024px)').addEventListener('change', () => iniciar(true), {signal});
            window.addEventListener('popstate', e => {
                if (location.pathname !== ruta || !nexaVistaCompacta()) return;
                const destino = this.opciones.find(o => o.clave === claveUrl());
                if (!destino && (claveUrl() || !actual)) return;
                e.stopImmediatePropagation();
                if (destino) this.abrir(destino, false);
                else this.menu();
            }, {signal, capture:true});
            this.$watch('activeTab', clave => {
                if (!nexaVistaCompacta()) {
                    actual = null;
                    return;
                }
                if (!actual || actual.clave === clave) return;
                const opcion = this.opciones.find(o => o.clave === clave);
                if (!opcion) return;
                actual = opcion;
                this.tituloSeccion = opcion.nombre;
                this.actualizarEstado();
                history.replaceState(history.state, '', opcion.url);
                cargar(clave);
            });
        },
        elegir(e, opcion) {
            if (e.ctrlKey || e.metaKey || e.shiftKey || e.altKey) return;
            e.preventDefault();
            history.pushState({htmx:true, nxMenu:ruta}, '', opcion.url);
            this.abrir(opcion, true);
        },
        abrir(opcion, enfocar) {
            actual = opcion;
            this.tituloSeccion = opcion.nombre;
            this.actualizarEstado();
            opcion.boton.click();
            if (!opcion.boton.hasAttribute('hx-get')) cargar(opcion.clave);
            if (enfocar) this.$nextTick(() => raiz.querySelector('.nx-seccion-cabecera h2').focus({preventScroll:true}));
        },
        reintentar() {
            // Los botones con "click once" ya consumieron su primer clic.
            const fallo = fallos.get(actual?.clave);
            if (!fallo) return;
            htmx.ajax('GET', fallo.url, {source:fallo.elt, target:fallo.target, swap:'innerHTML'});
        },
        menu() {
            const anterior = actual;
            actual = null;
            this.actualizarEstado();
            this.tituloSeccion = '';
            if (!anterior) return;
            this.$dispatch('nx-volver-secciones');
            this.$nextTick(() => raiz.querySelectorAll('a[data-seccion]').forEach(a => {
                if (a.dataset.seccion === anterior.clave) a.focus({preventScroll:true});
            }));
        },
        volverAlMenu() {
            if (history.state?.nxMenu === ruta) return history.back();
            const url = new URL(location.href);
            url.searchParams.delete('tab');
            history.replaceState(history.state, '', url);
            this.menu();
        },
        destroy() { eventos.abort(); }
    };
}

// Complemento de fragments/secciones. HTMX conserva los enlaces y el historial
// de pestañas del módulo. Solo intervenimos en el regreso a su cuadrícula.
function navegacionSecciones() {
    const esCompacta = nexaVistaCompacta;
    let mostrarMenu;
    return {
        activeTab: '',
        compacta: esCompacta(),
        tituloSeccion: '',
        iniciarSecciones(panel, signal) {
            const raiz = this.$el;
            const opciones = [...raiz.querySelectorAll('.nx-seccion-menu [data-seccion]')];
            const ruta = opciones[0].pathname;
            const opcion = clave => opciones.find(a => a.dataset.seccion === clave);
            const tabUrl = () => new URLSearchParams(location.search).get('tab');
            const seleccionar = clave => {
                this.activeTab = clave;
                this.tituloSeccion = opcion(clave)?.textContent.trim() || '';
            };
            const cargarInicial = () => {
                seleccionar(raiz.dataset.inicial);
                if (location.pathname === ruta) {
                    const url = new URL(location.href);
                    url.searchParams.set('tab', this.activeTab);
                    history.replaceState(history.state, '', url);
                }
                this.$nextTick(() => {
                    if (!signal.aborted && this.activeTab === raiz.dataset.inicial) htmx.trigger(panel, 'cargarSeccion');
                });
            };
            mostrarMenu = () => {
                const anterior = opcion(this.activeTab);
                seleccionar('');
                htmx.trigger(panel, 'htmx:abort');
                this.$nextTick(() => anterior?.focus({preventScroll:true}));
            };
            // En el menú no se solicita el contenido de la primera pestaña.
            if (!this.compacta || tabUrl()) cargarInicial();

            window.matchMedia('(width < 1024px)').addEventListener('change', () => {
                this.compacta = esCompacta();
                if (!this.compacta && !this.activeTab) cargarInicial();
            }, {signal});
            window.addEventListener('popstate', e => {
                if (!this.compacta || location.pathname !== ruta || tabUrl() || !this.activeTab) return;
                e.stopImmediatePropagation();
                mostrarMenu();
            }, {capture:true, signal});
            let desdeMenu = false;
            raiz.addEventListener('htmx:beforeRequest', e => {
                const {target, elt, xhr} = e.detail;
                if (target !== panel || !opciones.includes(elt)) return;
                desdeMenu = this.compacta && !this.activeTab;
                seleccionar(elt.dataset.seccion);
                xhr.addEventListener('loadend', () => {
                    // Si falló la carga, HTMX dejó la URL anterior.
                    if (signal.aborted || this.activeTab !== elt.dataset.seccion || tabUrl() === this.activeTab) return;
                    if (this.compacta && !tabUrl()) mostrarMenu();
                    else seleccionar(tabUrl() || raiz.dataset.inicial);
                }, {once:true});
            }, {signal});
            panel.addEventListener('htmx:afterSwap', e => {
                if (e.target !== panel) return;
                const enlace = opcion(tabUrl()) || opcion(raiz.dataset.inicial);
                seleccionar(enlace.dataset.seccion);
                if (!this.compacta) {
                    enlace.scrollIntoView({block:'nearest', inline:'nearest'});
                } else if (desdeMenu) {
                    history.replaceState({...history.state, desdeCuadricula:true}, '', location.href);
                    raiz.querySelector('.nx-seccion-cabecera h2').focus({preventScroll:true});
                }
                desdeMenu = false;
            }, {signal});
        },
        volverAlMenu() {
            if (history.state?.desdeCuadricula) {
                history.back();
                return;
            }
            // Un enlace directo puede ser la primera entrada del historial.
            const url = new URL(location.href);
            url.searchParams.delete('tab');
            history.replaceState(history.state, '', url);
            mostrarMenu();
        }
    };
}

function agendaModulo() {
    const eventos = new AbortController();
    const tablas = new WeakMap();
    return {
        ...navegacionSecciones(),
        init() {
            const raiz = this.$el;
            const modal = raiz.querySelector('#ag-modal');
            const confirmar = raiz.querySelector('#ag-confirmar');
            const ayuda = raiz.querySelector('.ag-ayuda');
            const escuchar = (evento, fn) => raiz.addEventListener(evento, fn, {signal:eventos.signal});
            this.iniciarSecciones(raiz.querySelector('#agenda-content'), eventos.signal);
            modal.addEventListener('close', () => modal.replaceChildren());
            escuchar('htmx:confirm', e => {
                const origen = e.detail.elt;
                const bajas = origen.matches('form[hx-post="/agenda/plan-trabajo"]')
                    ? [...origen.querySelectorAll('input[name=miembroIds]')].filter(c => c.defaultChecked && !c.checked) : [];
                const eliminadas = [...origen.querySelectorAll('input[name=eliminarIds]')];
                if (!origen.hasAttribute('hx-delete') && !origen.dataset.agConfirmar && !bajas.length && !eliminadas.length) return;
                e.preventDefault();
                if (confirmar.open) return;
                const datos = origen.dataset;
                const quitar = bajas.length || datos.deleteTitle?.startsWith('Quitar');
                const verbo = datos.agConfirmar || (quitar ? 'Quitar' : 'Eliminar');
                confirmar.querySelector('h3').textContent = datos.deleteTitle || datos.confirmar || verbo;
                const registro = origen.closest('tr')?.cells[0].textContent.trim();
                confirmar.querySelector('p').textContent = datos.deleteMessage ||
                    ('¿Deseas quitar «' + registro + '» del calendario institucional? El evento seguirá en el calendario del MEP.');
                confirmar.querySelector('.btn-primary').textContent = verbo;
                if (bajas.length || eliminadas.length) {
                    const efectos = [];
                    if (bajas.length) efectos.push('Se quitará del plan a ' +
                        bajas.map(c => c.closest('label').textContent.trim()).join(', ') +
                        '. Las tareas que no reasignes quedarán sin responsable.');
                    if (eliminadas.length) efectos.push('Se eliminarán del plan ' +
                        eliminadas.map(t => '«' + t.dataset.titulo + '»').join(', ') + '. Esta acción no se puede deshacer.');
                    confirmar.querySelector('h3').textContent = 'Guardar cambios en el plan';
                    confirmar.querySelector('p').textContent = efectos.join(' ');
                    confirmar.querySelector('.btn-primary').textContent = 'Guardar cambios';
                }
                confirmar.returnValue = '';
                confirmar.addEventListener('close', () => {
                    if (confirmar.returnValue === 'aceptar' && origen.isConnected) e.detail.issueRequest(true);
                }, {once:true});
                confirmar.showModal();
            });
            escuchar('htmx:configRequest', e => {
                if (e.detail.verb !== 'get' && e.detail.path?.startsWith('/agenda/actividad')) {
                    const filtros = raiz.querySelector('#actividad-subcontent .filters-bar');
                    if (filtros) {
                        e.detail.parameters.mesFiltro = filtros.elements.mes.value;
                        e.detail.parameters.categoriaFiltro = filtros.elements.categoria.value;
                        e.detail.parameters.textoFiltro = filtros.elements.filtro.value;
                    }
                }
            });
            escuchar('htmx:beforeRequest', e => {
                const {target, elt, xhr} = e.detail;
                if (target.id === 'calendario-content') {
                    const carga = raiz.querySelector('#agenda-loading');
                    carga.dataset.vista = new URL(elt.getAttribute('hx-get'), location.href).searchParams.get('vista') || 'mes';
                    xhr.addEventListener('loadend', () => delete carga.dataset.vista, {once:true});
                }
                if (['calendario-content','actividad-subcontent',
                     'actividad-institucion-tabla','actividad-mep-tabla'].includes(target.id)) {
                    if (target.id.endsWith('-tabla')) target.dataset.agBusy = '';
                    target.setAttribute('aria-busy', 'true');
                    xhr.addEventListener('loadend', () => {
                        delete target.dataset.agBusy;
                        target.removeAttribute('aria-busy');
                    });
                }
            });
            const prepararTablas = () => {
                for (const bloque of raiz.querySelectorAll('[data-ag-lista]')) {
                    if (!tablas.has(bloque)) tablas.set(bloque, listadoAgenda(bloque));
                    tablas.get(bloque)();
                }
            };
            prepararTablas();
            escuchar('htmx:afterSwap', e => {
                if (e.target.id === 'agenda-form-error') {
                    e.target.scrollIntoView({block:'nearest'});
                }
                if (e.target === modal) {
                    if (!modal.open) modal.showModal();
                    modal.scrollTop = 0;
                    modal.setAttribute('aria-label', modal.querySelector('.modal-title')?.textContent.trim() || 'Detalle de Agenda');
                    const foco = modal.querySelector('.modal-body input:not([type=hidden]),.modal-body textarea') || modal.querySelector('.close-btn');
                    foco?.focus({preventScroll:true});
                }
                if (modal.open && e.detail.requestConfig?.verb === 'delete' && e.target.id === 'actividad-institucion-tabla') modal.close();
                prepararTablas();
                ayuda.hidden = true;
            });
            escuchar('htmx:responseError', () => {
                window.dispatchEvent(new CustomEvent('notify', { detail:{type:'error',message:'No se pudo completar la solicitud de Agenda. Inténtalo de nuevo.'} }));
            });
            const pista = e => {
                const origen = e.target.closest('[data-ayuda],[data-ayuda-recorte]');
                if (!origen || modal.open) return;
                const recorte = origen.hasAttribute('data-ayuda-recorte');
                if (recorte && origen.scrollWidth <= origen.clientWidth) return;
                ayuda.classList.toggle('ag-texto-completo', recorte);
                ayuda.textContent = recorte ? origen.textContent : origen.getAttribute('aria-label') || origen.dataset.ayuda;
                ayuda.hidden = false;
                const r = origen.getBoundingClientRect();
                const margen = ayuda.offsetWidth / 2 + 6;
                ayuda.style.left = Math.max(margen,Math.min(innerWidth - margen,r.left + r.width / 2)) + 'px';
                ayuda.style.top = (r.top > ayuda.offsetHeight + 10 ? r.top - 5 : r.bottom + ayuda.offsetHeight + 5) + 'px';
            };
            for (const evento of ['mouseover','focusin']) escuchar(evento,pista);
            escuchar('keydown', e => { if (e.key === 'Escape') ayuda.hidden = true; });
            window.addEventListener('resize', () => { ayuda.hidden = true; }, {signal:eventos.signal});
            for (const evento of ['mouseout','focusout','click']) escuchar(evento, () => { ayuda.hidden = true; });
            window.addEventListener('scroll', () => { ayuda.hidden = true; }, {capture:true,signal:eventos.signal});
        },
        destroy() { eventos.abort(); }
    };
}

function personalPlanTrabajo() {
    const normalizar = texto => texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().trim();
    let opciones;
    return {
        abierto: false, arriba: false, alto: 300, resumen: '', sinResultados: false,
        tareas: [], quitadas: [], elegidos: [], secuencia: 0,
        init() {
            opciones = [...this.$el.querySelectorAll('.ag-personal-opcion')].map(fila => ({
                fila, casilla: fila.querySelector('input'), nombre: fila.textContent.trim(),
                clave: normalizar(fila.textContent)
            }));
            this.tareas = [...this.$el.querySelectorAll('[data-tarea]')].map(({dataset: t}) => ({
                clave: ++this.secuencia, id: t.tarea, titulo: t.titulo, tituloOriginal: t.titulo, descripcion: t.descripcion || '',
                estado: t.estado, estadoInicial: t.estado, responsable: t.responsable || ''
            }));
            this.actualizar();
        },
        actualizar() {
            this.elegidos = opciones.filter(o => o.casilla.checked).map(o => ({id: o.casilla.value, nombre: o.nombre}));
            this.resumen = this.elegidos.length > 1 ? this.elegidos.length + ' personas seleccionadas' : this.elegidos[0]?.nombre || '';
            for (const tarea of this.tareas) {
                if (!this.elegidos.some(p => p.id === tarea.responsable)) tarea.responsable = '';
            }
        },
        agregarTarea() {
            this.tareas.push({
                clave: ++this.secuencia, id: '', titulo: '', descripcion: '', estado: 'PENDIENTE', estadoInicial: '',
                responsable: this.elegidos.length === 1 ? this.elegidos[0].id : ''
            });
            this.$nextTick(() => {
                const filas = this.$root.querySelectorAll('.ag-plan-tarea');
                filas[filas.length - 1]?.querySelector('input[type=text]').focus();
            });
        },
        quitarTarea(indice) {
            const [tarea] = this.tareas.splice(indice, 1);
            if (tarea.id) this.quitadas.push(tarea);
            this.$nextTick(() => this.$root.querySelector('.ag-plan-tareas > button').focus());
        },
        restaurarTarea(tarea) {
            this.quitadas = this.quitadas.filter(t => t.id !== tarea.id);
            this.tareas.push(tarea);
            this.tareas.sort((a, b) => a.clave - b.clave);
            this.actualizar();
        },
        posicionar() {
            const boton = this.$refs.boton.getBoundingClientRect();
            const modal = this.$refs.boton.closest('.modal-body').getBoundingClientRect();
            const encima = boton.top - modal.top;
            const debajo = modal.bottom - boton.bottom;
            this.arriba = debajo < 316 && encima > debajo;
            this.alto = Math.min(300, Math.max(120, (this.arriba ? encima : debajo) - 16));
        },
        abrir() {
            this.posicionar();
            this.$refs.busqueda.value = '';
            this.filtrar();
            this.abierto = true;
            this.$nextTick(() => this.$refs.busqueda.focus({preventScroll:true}));
        },
        cerrar() {
            this.abierto = false;
            this.$refs.boton.focus({preventScroll:true});
        },
        filtrar() {
            const texto = normalizar(this.$refs.busqueda.value);
            for (const opcion of opciones) opcion.fila.hidden = !opcion.clave.includes(texto);
            this.sinResultados = opciones.every(o => o.fila.hidden);
            this.$refs.lista.scrollTop = 0;
        }
    };
}

// ── Componente Alpine: Distribución Porcentual (gestión académica) ──────────

function distribucionForm(el) {
    var campos = ['cotidiano', 'tareas', 'proyectos', 'examenes', 'asistencia'];
    var saved = {};
    campos.forEach(function (c) { saved[c] = parseInt(el.dataset[c], 10) || 0; });

    return {
        saved: saved,
        valores: Object.assign({}, saved),
        get total() {
            var self = this;
            return campos.reduce(function (sum, c) { return sum + (parseInt(self.valores[c], 10) || 0); }, 0);
        },
        restablecer: function (campo) {
            this.valores[campo] = this.saved[campo];
        }
    };
}

// Selector de destinatarios del formulario de oficios.
function toggleTipoDestinatario(tipo) {
    var wrapU = document.getElementById('wrap-destinatario-usuario');
    var wrapI = document.getElementById('wrap-destinatario-direccion');
    var selU  = document.getElementById('destinatario-usuario');
    var selI  = document.getElementById('destinatario-direccion');
    if (!wrapU || !wrapI) return;

    if (tipo === 'USUARIO') {
        wrapU.style.display = '';
        if (selU) selU.disabled = false;
        wrapI.style.display = 'none';
        if (selI) selI.disabled = true;
    } else {
        wrapI.style.display = '';
        if (selI) selI.disabled = false;
        wrapU.style.display = 'none';
        if (selU) selU.disabled = true;
    }
}

function abrirSolicitudModal() {
    const el = document.getElementById('solicitudes-modal-container');
    if (!el) {
        return;
    }
    el.style.display = 'block';
    setTimeout(function () {
        el.classList.remove('dir-modal-closing');
        el.classList.add('dir-modal-visible');
    }, 0);
}

function cerrarSolicitudModal() {
    const el = document.getElementById('solicitudes-modal-container');
    if (!el) {
        return;
    }
    el.classList.remove('dir-modal-visible');
    el.classList.add('dir-modal-closing');
    setTimeout(function () {
        el.style.display = 'none';
        el.classList.remove('dir-modal-closing');
    }, 180);
}

function abrirEntregasModal() {
    const el = document.getElementById('entregas-modal-container');
    if (!el) return;
    el.style.display = 'block';
    setTimeout(function () {
        el.classList.remove('dir-modal-closing');
        el.classList.add('dir-modal-visible');
    }, 0);
}

function cerrarEntregasModal() {
    const el = document.getElementById('entregas-modal-container');
    if (!el) return;
    el.classList.remove('dir-modal-visible');
    el.classList.add('dir-modal-closing');
    setTimeout(function () {
        el.style.display = 'none';
        el.classList.remove('dir-modal-closing');
        el.innerHTML = '';
        // Lo que está detrás pudo cambiar (estado de una entrega, lista de mantenimiento...)
        const filtros = document.getElementById('entregas-filtros');
        const mantenimiento = document.getElementById('entregas-mantenimiento-panel');
        if (filtros) {
            htmx.trigger(filtros, 'submit');
        } else if (mantenimiento) {
            htmx.ajax('GET', '/entregas-academicas/mantenimiento', { target: '#entregas-mantenimiento-panel', swap: 'outerHTML' });
        }
    }, 180);
}

function animarEvento(el, visible) {
    if (visible) {
        el.style.display = '';
        requestAnimationFrame(function () {
            el.classList.remove('oculto');
        });
        return;
    }
    el.classList.add('oculto');
    el.addEventListener('transitionend', function ocultarAlTerminar(e) {
        if (e.target !== el) return;
        el.removeEventListener('transitionend', ocultarAlTerminar);
        if (el.classList.contains('oculto')) {
            el.style.display = 'none';
        }
    });
}

function toggleCalendarioTipo(tipo, visible) {
    document.querySelectorAll('.cal-event.event-' + tipo).forEach(function (el) {
        animarEvento(el, visible);
    });
    document.querySelectorAll('.dia-evento-row[data-tipo-clase="event-' + tipo + '"]').forEach(el => {
        el.hidden = !visible;
    });
}

function mostrarDetalleEvento(el, evt) {
    evt.stopPropagation();
    var pop = document.getElementById('evento-popover');
    if (!pop) return;

    pop.querySelector('.evento-popover-icono').textContent = el.dataset.icono || '';
    pop.querySelector('.evento-popover-tipo').textContent = el.dataset.tipoLabel || '';
    pop.querySelector('.evento-popover-tipo').className = 'evento-popover-tipo ' + (el.dataset.tipoClase || '');
    pop.querySelector('.evento-popover-titulo').textContent = el.dataset.titulo || '';
    pop.querySelector('.evento-popover-fecha').textContent = el.dataset.fecha || '';

    var desc = pop.querySelector('.evento-popover-desc');
    if (el.dataset.descripcion) {
        desc.textContent = el.dataset.descripcion;
        desc.style.display = '';
    } else {
        desc.style.display = 'none';
    }

    var link = pop.querySelector('.evento-popover-link');
    if (el.dataset.enlace) {
        link.href = el.dataset.enlace;
        link.style.display = '';
    } else {
        link.style.display = 'none';
    }

    pop.style.display = 'block';
    pop.style.visibility = 'hidden';
    pop.classList.remove('visible');

    var rect = el.getBoundingClientRect();
    var margin = 12;
    var popWidth = pop.offsetWidth;
    var popHeight = pop.offsetHeight;

    var left = rect.right + margin;
    var origenIzquierda = true;
    if (left + popWidth > window.innerWidth - 8) {
        left = rect.left - popWidth - margin;
        origenIzquierda = false;
    }
    if (left < 8) left = Math.max(8, Math.min(rect.left, window.innerWidth - popWidth - 8));

    var top = rect.top;
    if (top + popHeight > window.innerHeight - 8) top = window.innerHeight - popHeight - 8;
    if (top < 8) top = 8;

    pop.style.left = left + 'px';
    pop.style.top = top + 'px';
    pop.style.transformOrigin = origenIzquierda ? 'left top' : 'right top';
    pop.style.visibility = 'visible';

    requestAnimationFrame(function () { pop.classList.add('visible'); });
}

function cerrarEventoPopover() {
    var pop = document.getElementById('evento-popover');
    if (!pop || pop.style.display === 'none') return;
    pop.classList.remove('visible');
    setTimeout(function () { pop.style.display = 'none'; }, 150);
}

document.addEventListener('click', function (e) {
    var pop = document.getElementById('evento-popover');
    if (pop && pop.style.display !== 'none' && !pop.contains(e.target)) {
        cerrarEventoPopover();
    }
});

document.addEventListener('keydown', function (e) {
    if (e.key === 'Escape') cerrarEventoPopover();
});

function _desmontarAcademicSelect(sel) {
    if (!sel || !sel.classList.contains('academic-native-select')) return;
    var wrap = sel.parentElement;
    if (!wrap || !wrap.classList.contains('academic-select')) return;
    if (wrap._academicPanel) wrap._academicPanel.remove();
    wrap.parentNode.insertBefore(sel, wrap);
    wrap.remove();
    sel.classList.remove('academic-native-select');
    delete sel.dataset.academicSelect;
}

// ── Posicionamiento inteligente de dropdowns ─────────────────────────────────

function posicionarDropdown(trigger, panel, gap) {
    gap = gap || 6;
    var rect       = trigger.getBoundingClientRect();
    var maxH       = parseInt(window.getComputedStyle(panel).maxHeight) || 240;
    var spaceBelow = window.innerHeight - rect.bottom - gap;
    var spaceAbove = rect.top - gap;

    panel.style.width = rect.width + 'px';
    panel.style.left  = rect.left + 'px';
    panel.style.right = 'auto';

    if (spaceBelow >= maxH) {
        panel.style.top       = (rect.bottom + gap) + 'px';
        panel.style.bottom    = 'auto';
        panel.style.maxHeight = maxH + 'px';
    } else if (spaceAbove >= spaceBelow) {
        panel.style.top       = 'auto';
        panel.style.bottom    = (window.innerHeight - rect.top + gap) + 'px';
        panel.style.maxHeight = Math.min(maxH, Math.max(spaceAbove, 80)) + 'px';
    } else {
        panel.style.top       = (rect.bottom + gap) + 'px';
        panel.style.bottom    = 'auto';
        panel.style.maxHeight = Math.min(maxH, Math.max(spaceBelow, 80)) + 'px';
    }
}

// ── Modal global (#modal-container) ──────────────────────────────────────────

function abrirModalAcademico() {
    var modal = document.getElementById('modal-container');
    if (!modal) return;
    modal.classList.remove('modal-closing');
    modal.classList.add('show');
}

function cerrarModalAcademico() {
    var modal = document.getElementById('modal-container');
    if (!modal || !modal.classList.contains('show')) return;
    modal.classList.add('modal-closing');
    setTimeout(function () {
        modal.classList.remove('show', 'modal-closing');
        modal.innerHTML = '';
    }, 180);
}

// Recalcula en el cliente la calificación (puntos obtenidos / puntos totales * 100) de una fila de
// evaluación, sin ida y vuelta al servidor, y valida que los puntos ingresados no superen el total
// del indicador (borde rojo en el input + mensaje arriba del modal). El guardado real ocurre solo
// al pulsar "Guardar calificaciones".
function calcularCalificacionDesdeInput(input, puntosTotales) {
    var fila = input.closest('tr');
    var span = fila ? fila.querySelector('.calificacion-calculada') : null;
    var puntos = parseFloat(input.value);
    var excede = !isNaN(puntos) && !!puntosTotales && puntos > puntosTotales;

    input.classList.toggle('input-invalido', excede);

    if (span) {
        span.textContent = (!isNaN(puntos) && puntosTotales) ? Math.round((puntos / puntosTotales) * 100) + '%' : '—';
    }

    var dialog = input.closest('.modal-dialog');
    if (!dialog) return;
    var hayInvalidos = dialog.querySelectorAll('.input-invalido').length > 0;

    var errorBox = dialog.querySelector('.validacion-puntos-error');
    if (errorBox) {
        if (hayInvalidos) {
            errorBox.textContent = 'Los puntos obtenidos no pueden superar el total de ' + puntosTotales + ' puntos.';
            errorBox.style.display = '';
        } else {
            errorBox.style.display = 'none';
        }
    }

    var btnGuardar = dialog.querySelector('.btn-guardar-calificaciones');
    if (btnGuardar) {
        btnGuardar.disabled = hayInvalidos;
        btnGuardar.classList.toggle('btn-disabled', hayInvalidos);
    }
}

// Close modal on backdrop click or Escape
if (!window._modalGlobalEventsRegistered) {
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') cerrarModalAcademico();
    });
    document.addEventListener('click', function (e) {
        var modal = document.getElementById('modal-container');
        if (modal && modal.classList.contains('show') && e.target === modal && !modal.querySelector('.cr-modal')) {
            cerrarModalAcademico();
        }
    });
    window._modalGlobalEventsRegistered = true;
}

// ── Delete confirmation modal ─────────────────────────────────────────────────

function abrirConfirmacionAcademica(trigger) {
    window.academicDeleteRequest = {
        url: trigger.dataset.deleteUrl,
        method: trigger.dataset.deleteMethod || 'DELETE',
        target: trigger.dataset.deleteTarget,
        swap: trigger.dataset.deleteSwap || 'innerHTML',
        onComplete: trigger.dataset.deleteOncomplete || null,
        context: trigger.dataset.deleteContext || null
    };
    document.getElementById('academic-delete-title').textContent =
        trigger.dataset.deleteTitle || 'Confirmar eliminación';
    document.getElementById('academic-delete-message').textContent =
        trigger.dataset.deleteMessage || '¿Deseas eliminar este registro?';
    var btnConfirmar = document.getElementById('academic-delete-confirm-btn');
    if (btnConfirmar) {
        btnConfirmar.textContent = trigger.dataset.deleteConfirmLabel || 'Eliminar';
        btnConfirmar.className = trigger.dataset.deleteConfirmClass || 'btn btn-destructive';
    }
    var dialogo = document.querySelector('#academic-delete-modal .academic-delete-dialog');
    if (dialogo) {
        dialogo.classList.toggle('academic-delete-dialog--positivo', trigger.dataset.deleteVariant === 'positivo');
    }
    var icono = document.querySelector('#academic-delete-modal .academic-delete-icon');
    if (icono) {
        icono.textContent = trigger.dataset.deleteIcon || '!';
    }
    var modal = document.getElementById('academic-delete-modal');
    modal.style.display = 'flex';
    void modal.offsetWidth;
    modal.classList.add('modal-visible');
}

function cerrarConfirmacionAcademica() {
    var modal = document.getElementById('academic-delete-modal');
    if (modal && modal.style.display !== 'none') {
        modal.classList.remove('modal-visible');
        modal.classList.add('modal-closing');
        setTimeout(function () {
            modal.style.display = 'none';
            modal.classList.remove('modal-closing');
        }, 180);
    }
    window.academicDeleteRequest = null;
}

function confirmarEliminacionAcademica() {
    var req = window.academicDeleteRequest;
    if (!req || !req.url || !req.target) { cerrarConfirmacionAcademica(); return; }
    htmx.ajax(req.method, req.url, { target: req.target, swap: req.swap })
        .then(function () {
            if (req.onComplete && typeof window[req.onComplete] === 'function') {
                window[req.onComplete](req.context);
            }
            cerrarConfirmacionAcademica();
        });
}



// ── Custom Select (academic-select) ──────────────────────────────────────────

function cerrarSelectoresAcademicos(excepto) {
    document.querySelectorAll('.academic-select.open').forEach(function (s) {
        if (s !== excepto) {
            s.classList.remove('open');
            var t = s.querySelector('.academic-select-trigger');
            if (t) t.setAttribute('aria-expanded', 'false');
            var panel = s._academicPanel;
            if (panel) panel.classList.remove('is-open');
        }
    });
}

function inicializarSelectoresAcademicos(root) {
    document.querySelectorAll('.academic-select-options').forEach(function (panel) {
        var vivo = false;
        document.querySelectorAll('.academic-select').forEach(function (wrap) {
            if (wrap._academicPanel === panel) vivo = true;
        });
        if (!vivo) panel.remove();
    });

    (root || document).querySelectorAll('select.form-input:not([data-academic-select])').forEach(function (native) {
        native.dataset.academicSelect = 'true';
        native.classList.add('academic-native-select');

        var wrap = document.createElement('div');
        wrap.className = 'academic-select';

        var trigger = document.createElement('button');
        trigger.type = 'button';
        trigger.className = 'academic-select-trigger';
        trigger.disabled = native.disabled;
        trigger.setAttribute('aria-haspopup', 'listbox');
        trigger.setAttribute('aria-expanded', 'false');

        var label = document.createElement('span');
        var arrow = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        arrow.setAttribute('class', 'academic-select-arrow');
        arrow.setAttribute('viewBox', '0 0 24 24');
        arrow.setAttribute('fill', 'none');
        arrow.setAttribute('stroke', 'currentColor');
        arrow.setAttribute('stroke-width', '2');
        arrow.innerHTML = '<polyline points="6 9 12 15 18 9"></polyline>';
        trigger.append(label, arrow);

        var opts = document.createElement('div');
        opts.className = 'academic-select-options';
        opts.setAttribute('role', 'listbox');

        function sync() {
            var sel = native.options[native.selectedIndex];
            label.textContent = sel ? sel.textContent.trim() : '';
            label.classList.toggle('academic-select-placeholder', !sel || !sel.value);
            opts.querySelectorAll('.academic-select-option').forEach(function (o) {
                o.classList.toggle('selected', o.dataset.value === native.value);
            });
        }

        function normalizar(texto) {
            return (texto || '').toString().normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
        }

        var searchable = native.hasAttribute('data-search');
        var searchInput = null;
        var emptyMsg = null;

        if (searchable) {
            var searchWrap = document.createElement('div');
            searchWrap.className = 'academic-select-search';
            searchInput = document.createElement('input');
            searchInput.type = 'search';
            searchInput.className = 'academic-select-search-input';
            searchInput.placeholder = native.getAttribute('data-search-placeholder') || 'Buscar...';
            searchInput.setAttribute('aria-label', searchInput.placeholder);
            searchInput.autocomplete = 'off';
            searchWrap.appendChild(searchInput);
            opts.appendChild(searchWrap);

            emptyMsg = document.createElement('div');
            emptyMsg.className = 'academic-select-empty';
            emptyMsg.textContent = 'Sin coincidencias';
            emptyMsg.hidden = true;
            opts.appendChild(emptyMsg);

            function filtrar(q) {
                var nq = normalizar(q);
                var qNum = nq.replace(/\D/g, '');
                var visibles = 0;
                opts.querySelectorAll('.academic-select-option').forEach(function (o) {
                    var hay = normalizar(o.textContent + ' ' + (o.dataset.search || ''));
                    var ok = !nq || hay.indexOf(nq) !== -1
                        || (qNum.length >= 4 && hay.replace(/\D/g, '').indexOf(qNum) !== -1);
                    o.hidden = !ok;
                    if (ok) visibles++;
                });
                emptyMsg.hidden = visibles > 0;
            }

            searchInput.addEventListener('click', function (e) { e.stopPropagation(); });
            searchInput.addEventListener('mousedown', function (e) { e.stopPropagation(); });
            searchInput.addEventListener('keydown', function (e) {
                e.stopPropagation();
                if (e.key === 'Escape') {
                    searchInput.value = '';
                    filtrar('');
                    cerrarSelectoresAcademicos();
                    trigger.focus();
                }
            });
            searchInput.addEventListener('input', function () { filtrar(searchInput.value); });
        }

        Array.from(native.options).forEach(function (o) {
            if (o.hidden || o.disabled) return;
            var btn = document.createElement('button');
            btn.type = 'button';
            btn.className = 'academic-select-option';
            btn.dataset.value = o.value;
            if (o.dataset.search) btn.dataset.search = o.dataset.search;
            btn.setAttribute('role', 'option');
            if (o.dataset.role) {
                var nameSpan = document.createElement('span');
                nameSpan.className = 'academic-select-option-label';
                nameSpan.textContent = o.textContent.trim();
                var badge = document.createElement('span');
                badge.className = 'badge badge-primary';
                badge.textContent = o.dataset.role;
                btn.append(nameSpan, badge);
            } else {
                btn.textContent = o.textContent.trim();
            }
            btn.addEventListener('click', function () {
                native.value = btn.dataset.value;
                sync();
                wrap.classList.remove('open');
                trigger.setAttribute('aria-expanded', 'false');
                opts.classList.remove('is-open');
                native.dispatchEvent(new Event('change', { bubbles: true }));
            });
            opts.appendChild(btn);
        });

        trigger.addEventListener('click', function () {
            var open = !wrap.classList.contains('open');
            cerrarSelectoresAcademicos(wrap);
            if (open) {
                posicionarDropdown(trigger, opts, 6);
                opts.classList.add('is-open');
                if (searchInput) {
                    searchInput.value = '';
                    opts.querySelectorAll('.academic-select-option').forEach(function (o) { o.hidden = false; });
                    if (emptyMsg) emptyMsg.hidden = true;
                    setTimeout(function () { searchInput.focus(); }, 30);
                }
            } else {
                opts.classList.remove('is-open');
            }
            wrap.classList.toggle('open', open);
            trigger.setAttribute('aria-expanded', String(open));
        });

        native.addEventListener('change', sync);
        native.parentNode.insertBefore(wrap, native);
        wrap.append(native, trigger);
        // Teleport opts to body (escapes overflow/modal constraints)
        opts.style.position = 'fixed';
        opts.style.right = 'auto';
        document.body.appendChild(opts);
        wrap._academicPanel = opts;
        wrap._academicSync  = sync;
        sync();
    });
}

if (!window.academicSelectEventsRegistered) {
    document.addEventListener('click', function (e) {
        if (!e.target.closest('.academic-select') && !e.target.closest('.academic-select-options')) {
            cerrarSelectoresAcademicos();
        }
    });
    document.addEventListener('keydown', function (e) {
        if (e.key === 'Escape') cerrarSelectoresAcademicos();
    });
    window.addEventListener('scroll', function (e) {
        // No cerrar si el scroll ocurre dentro del panel de opciones
        if (e.target && typeof e.target.closest === 'function' &&
            e.target.closest('.academic-select-options')) return;
        cerrarSelectoresAcademicos();
    }, true);
    document.addEventListener('htmx:load', function (e) {
        inicializarSelectoresAcademicos(e.detail.elt);
    });
    window.academicSelectEventsRegistered = true;
}

if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', function () { inicializarSelectoresAcademicos(document); });
} else {
    inicializarSelectoresAcademicos(document);
}

// ── Componente Alpine: Nube Nexa ─────────────────────────────────────────────

function nubeCompartirComponente() {
    return {
        todos: false,
        seleccionados: [],
        busqueda: '',
        confirmarId: null,
        personas: [],
        init() {
            this.personas = Array.from(this.$el.querySelectorAll('[data-persona]'))
                .map((el) => el.dataset.persona || '');
        },
        nombresSinVer() {
            const marcas = Array.from(this.$el.querySelectorAll('[data-sin-ver="true"]'));
            if (this.todos) {
                return marcas.map((el) => el.dataset.persona).filter(Boolean);
            }
            const elegidos = new Set(this.seleccionados.map(String));
            return marcas
                .filter((el) => elegidos.has((el.querySelector('input') || {}).value))
                .map((el) => el.dataset.persona)
                .filter(Boolean);
        },
        coincide(nombre) {
            const consulta = this.busqueda.trim().toLowerCase();
            if (!consulta) {
                return true;
            }
            return (nombre || '').toLowerCase().includes(consulta);
        },
        sinResultados() {
            const consulta = this.busqueda.trim().toLowerCase();
            if (!consulta || this.todos) {
                return false;
            }
            return !this.personas.some((nombre) => nombre.toLowerCase().includes(consulta));
        },
        textoSeleccion() {
            const cantidad = this.seleccionados.length;
            if (cantidad === 0) {
                return 'Selecciona al menos una persona.';
            }
            return cantidad === 1 ? '1 persona seleccionada.' : cantidad + ' personas seleccionadas.';
        }
    };
}

function nubeNexaComponente() {
    return {
        nuevoDropdownOpen: false,
        folderModalOpen: false,

        vistaModo: localStorage.getItem('nubeVistaModo') === 'lista' ? 'lista' : 'cuadricula',
        orden: localStorage.getItem('nubeOrden') || 'predeterminado',

        activeContextMenu: null,

        draggingId: null,
        dragOverId: null,

        renameModalOpen: false,

        nodeId: null,
        nodeName: '',

        detailsPanelOpen: false,
        detailsData: { id: null, nombre: '', esCarpeta: false, extension: '', tamanoBytes: null, itemCount: null, fecha: '', propietario: '', ultimoAcceso: '', descripcion: '', puedeEditar: false, iconoHtml: '' },
        detailsDescripcionEditando: false,
        detailsDescripcionBorrador: '',
        detailsDescripcionGuardando: false,
        detailsVideoThumb: null,

        previewModalOpen: false,
        previewId: null,
        previewName: '',
        previewExtension: '',
        previewType: '',
        _closeTimer: null,

        sendModalOpen: false,
        sendMethod: 'whatsapp',
        sendType: 'system',
        sendDestination: '',
        enviando: false,

        init() {
            this.$watch('vistaModo', (valor) => localStorage.setItem('nubeVistaModo', valor));
            this.$watch('orden', (valor) => localStorage.setItem('nubeOrden', valor));
            this.$el.addEventListener('htmx:afterSwap', (evento) => {
                const el = evento.detail && evento.detail.elt;
                if (!el || el.id === 'nube-content-area' || el.id === 'nube-lista') {
                    this.marcarOrdenServidor();
                    this.aplicarOrden();
                }
            });
            this.marcarOrdenServidor();
            this.aplicarOrden();
        },

        cerrarConEscape() {
            if (this.sendModalOpen) {
                this.closeSendModal();
            } else if (this.previewModalOpen) {
                this.closePreviewModal();
            } else if (this.folderModalOpen) {
                this.closeFolderModal();
            } else if (this.renameModalOpen) {
                this.closeRenameModal();
            } else if (this.detailsPanelOpen) {
                this.closeDetailsPanel();
            } else {
                cerrarModalDinamicoNube();
                cerrarConfirmacionNube();
            }
        },

        cambiarVista(modo) {
            this.vistaModo = modo;
        },

        cambiarOrden(valor) {
            this.orden = valor;
            this.aplicarOrden();
        },

        marcarOrdenServidor() {
            document.querySelectorAll('#nube-content-area .nube-grid').forEach((grid) => {
                Array.from(grid.children)
                    .filter((hijo) => hijo.classList && hijo.classList.contains('item-card'))
                    .forEach((tarjeta, indice) => { tarjeta.dataset.ordenServidor = indice; });
            });
        },

        aplicarOrden() {
            const [campo, direccion] = (this.orden || 'predeterminado').split('-');
            const factor = direccion === 'desc' ? -1 : 1;
            document.querySelectorAll('#nube-content-area .nube-grid').forEach((grid) => {
                const tarjetas = Array.from(grid.children)
                    .filter((hijo) => hijo.classList && hijo.classList.contains('item-card'));
                tarjetas.sort((a, b) => {
                    if (campo === 'predeterminado') {
                        return ((Number(a.dataset.ordenServidor) || 0) - (Number(b.dataset.ordenServidor) || 0)) * factor;
                    }
                    if (campo === 'fecha') {
                        return ((Number(a.dataset.fecha) || 0) - (Number(b.dataset.fecha) || 0)) * factor;
                    }
                    if (campo === 'tamano') {
                        return ((Number(a.dataset.tamano) || 0) - (Number(b.dataset.tamano) || 0)) * factor;
                    }
                    return (a.dataset.nombre || '')
                        .localeCompare(b.dataset.nombre || '', 'es', { numeric: true, sensitivity: 'base' }) * factor;
                });
                tarjetas.forEach((tarjeta) => grid.appendChild(tarjeta));
            });
        },

        toggleNuevoDropdown() {
            this.nuevoDropdownOpen = !this.nuevoDropdownOpen;
        },

        openFolderModal() {
            this.folderModalOpen = true;
            this.nuevoDropdownOpen = false;
            setTimeout(() => {
                const input = document.getElementById('newFolderInput');
                if (input) {
                    input.value = '';
                    input.focus();
                }
            }, 50);
        },

        closeFolderModal() {
            this.folderModalOpen = false;
        },

        openPreviewModal(id, nombre, extension) {
            if (this._closeTimer) {
                clearTimeout(this._closeTimer);
                this._closeTimer = null;
            }
            this.previewId = id;
            this.previewName = nombre;

            const ext = (extension || '').replace('.', '').toLowerCase();
            this.previewExtension = ext;

            if (['pdf'].includes(ext)) {
                this.previewType = 'pdf';
            } else if (['docx', 'doc', 'xlsx', 'xls', 'pptx', 'ppt', 'odt', 'ods', 'odp'].includes(ext)) {
                this.previewType = 'office';
            } else if (['png', 'jpg', 'jpeg', 'gif', 'webp'].includes(ext)) {
                this.previewType = 'image';
            } else if (['txt', 'csv', 'json', 'xml', 'md'].includes(ext)) {
                this.previewType = 'text';
            } else if (['mp4', 'webm'].includes(ext)) {
                this.previewType = 'video';
            } else if (['mp3', 'wav'].includes(ext)) {
                this.previewType = 'audio';
            } else {
                this.previewType = 'unsupported';
            }

            this.previewModalOpen = true;
            htmx.ajax('POST', '/nube-nexa/registrar-acceso/' + id, { swap: 'none' });
        },

        closePreviewModal() {
            const contentArea = document.getElementById('nube-content-area');
            const estabaEnRecientes = contentArea?.dataset.recientes === 'true';

            this.previewModalOpen = false;
            this._closeTimer = setTimeout(() => {
                this.previewId = null;
                this._closeTimer = null;
            }, 300);

            if (estabaEnRecientes) {
                htmx.ajax('GET', '/nube-nexa/recientes', { target: '#nube-content-area', swap: 'outerHTML' });
            }
        },

        toggleContextMenu(id) {
            this.activeContextMenu = this.activeContextMenu === id ? null : id;
        },

        moverArrastrando(id, destinoId) {
            const padreId = document.getElementById('nube-content-area')?.dataset.carpetaActualId || '';
            htmx.ajax('POST', '/nube-nexa/mover', {
                target: '#nube-content-area',
                swap: 'outerHTML',
                values: { id: id, destinoId: destinoId || '', padreId: padreId }
            });
        },

        openDetailsPanel(el) {
            const d = el.dataset;
            let iconoHtml = '';
            if (d.esCarpeta !== 'true') {
                const card = el.closest('.item-card');
                const iconSvg = card ? card.querySelector('.item-icon svg') : null;
                if (iconSvg) iconoHtml = iconSvg.outerHTML;
            }

            this.detailsData = {
                id: d.id,
                nombre: d.nombre,
                esCarpeta: d.esCarpeta === 'true',
                extension: d.extension || '',
                tamanoBytes: d.tamanoBytes ? parseInt(d.tamanoBytes, 10) : null,
                itemCount: d.itemCount !== undefined ? parseInt(d.itemCount, 10) : null,
                fecha: d.fecha || '',
                propietario: d.propietario || '',
                ultimoAcceso: d.ultimoAcceso || '',
                descripcion: d.descripcion || '',
                puedeEditar: d.puedeEditar === 'true',
                iconoHtml: iconoHtml
            };
            this.detailsPanelOpen = true;
            this.detailsDescripcionEditando = false;

            this.detailsVideoThumb = null;
            if (this.detailsPreviewTipo() === 'video') {
                this.capturarFrameVideo(d.id);
            }
        },

        capturarFrameVideo(id) {
            const video = document.createElement('video');
            video.preload = 'metadata';
            video.muted = true;
            video.src = '/nube-nexa/archivos/ver/' + id;

            video.addEventListener('loadedmetadata', () => {
                const dur = video.duration;
                video.currentTime = (isFinite(dur) && dur > 0) ? (dur * 0.1 + Math.random() * dur * 0.8) : 0;
            });

            video.addEventListener('seeked', () => {
                const canvas = document.createElement('canvas');
                canvas.width = video.videoWidth || 320;
                canvas.height = video.videoHeight || 180;
                try {
                    canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
                    this.detailsVideoThumb = canvas.toDataURL('image/jpeg', 0.8);
                } catch (e) {
                    this.detailsVideoThumb = null;
                }
            }, { once: true });

            video.addEventListener('error', () => { this.detailsVideoThumb = null; });
        },

        closeDetailsPanel() {
            this.detailsPanelOpen = false;
            this.detailsDescripcionEditando = false;
        },

        iniciarEdicionDescripcion() {
            this.detailsDescripcionBorrador = this.detailsData.descripcion;
            this.detailsDescripcionEditando = true;
            setTimeout(() => {
                const input = document.getElementById('detailsDescripcionInput');
                if (input) input.focus();
            }, 50);
        },

        cancelarEdicionDescripcion() {
            this.detailsDescripcionEditando = false;
        },

        guardarDescripcion() {
            const id = this.detailsData.id;
            const csrfToken = document.querySelector('meta[name="_csrf"]').getAttribute('content');
            const csrfHeader = document.querySelector('meta[name="_csrf_header"]').getAttribute('content');

            this.detailsDescripcionGuardando = true;
            fetch('/nube-nexa/descripcion', {
                method: 'POST',
                headers: {
                    'Content-Type': 'application/x-www-form-urlencoded',
                    [csrfHeader]: csrfToken
                },
                body: 'id=' + encodeURIComponent(id) + '&descripcion=' + encodeURIComponent(this.detailsDescripcionBorrador || '')
            })
                .then((r) => r.json().then((data) => ({ ok: r.ok, data })).catch(() => ({ ok: r.ok, data: null })))
                .then((respuesta) => {
                    if (!respuesta.ok) {
                        const mensaje = respuesta.data && respuesta.data.mensaje
                            ? respuesta.data.mensaje
                            : 'No se pudo guardar la descripción.';
                        mostrarErrorNube(mensaje);
                        return;
                    }
                    const guardada = (respuesta.data && respuesta.data.descripcion) || '';
                    this.detailsData.descripcion = guardada;
                    this.detailsDescripcionEditando = false;
                    document.querySelectorAll('#nube-content-area [data-id="' + id + '"][data-descripcion]')
                        .forEach((btn) => { btn.dataset.descripcion = guardada; });
                })
                .catch(() => mostrarErrorNube('No se pudo guardar la descripción.'))
                .finally(() => { this.detailsDescripcionGuardando = false; });
        },

        detailsTipoTexto() {
            if (this.detailsData.esCarpeta) return 'Carpeta';
            return this.detailsData.extension ? 'Archivo ' + this.detailsData.extension.toUpperCase() : 'Archivo';
        },

        detailsPreviewTipo() {
            if (this.detailsData.esCarpeta || !this.detailsData.id) return null;
            const ext = (this.detailsData.extension || '').toLowerCase();
            if (ext === 'pdf') return 'pdf';
            if (['png', 'jpg', 'jpeg', 'gif', 'webp'].includes(ext)) return 'image';
            if (['mp4', 'webm'].includes(ext)) return 'video';
            return null;
        },

        detailsTamanoTexto() {
            if (this.detailsData.esCarpeta) {
                const n = this.detailsData.itemCount || 0;
                return n === 0 ? 'Vacía' : (n + ' elemento' + (n > 1 ? 's' : ''));
            }
            const bytes = this.detailsData.tamanoBytes;
            if (!bytes && bytes !== 0) return '—';
            if (bytes < 1024) return bytes + ' B';
            if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB';
            return (bytes / (1024 * 1024)).toFixed(1) + ' MB';
        },

        openRenameModal(id, nombre) {
            this.nodeId = id;
            this.nodeName = nombre;
            this.renameModalOpen = true;
            this.activeContextMenu = null;
            setTimeout(() => {
                const input = document.getElementById('renameInput');
                if (input) {
                    input.focus();
                    input.select();
                }
            }, 50);
        },

        closeRenameModal() {
            this.renameModalOpen = false;
        },

        openSendModal() {
            if (!this.previewId) return;
            this.sendModalOpen = true;
            this.sendMethod = 'whatsapp';
            this.sendType = 'system';
            this.sendDestination = '';
            htmx.ajax('GET', '/nube-nexa/contactos', {
                target: '#nube-contactos-select',
                swap: 'innerHTML'
            });
        },

        closeSendModal() {
            this.sendModalOpen = false;
        },

        executeSendDocument() {
            if (!this.previewId || this.enviando) {
                return;
            }
            if (!this.sendDestination || !this.sendDestination.trim()) {
                mostrarErrorNube(this.sendType === 'system' ? 'Selecciona un contacto.' : 'Indica el destinatario.');
                return;
            }
            this.enviando = true;
            const valores = {
                id: String(this.previewId),
                medio: this.sendMethod,
                tipo: this.sendType,
                destino: this.sendDestination.trim()
            };
            solicitarNube('/nube-nexa/preparar-envio', valores, document.body, 'none')
                .then((info) => {
                    if (!respuestaNubeOk(info)) {
                        avisarErrorNube(info, 'No se pudo preparar el envío.');
                        return;
                    }
                    const datos = JSON.parse(info.xhr.responseText);
                    if (!datos || !datos.abrir) {
                        mostrarErrorNube('No se pudo preparar el envío.');
                        return;
                    }
                    const ventana = window.open(datos.abrir, '_blank', 'noopener');
                    if (!ventana) {
                        mostrarErrorNube('El navegador bloqueó la ventana. Permite ventanas emergentes para enviar.');
                        return;
                    }
                    this.closeSendModal();
                })
                .catch(() => mostrarErrorNube('No se pudo preparar el envío.'))
                .finally(() => { this.enviando = false; });
        }
    };
}

function subirArchivoNube(input) {
    if (!input || window.subidaNubeEnCurso) {
        if (input) {
            input.value = '';
        }
        return;
    }
    const archivo = input.files && input.files[0];
    const padreInput = document.getElementById('uploadPadreId');
    const padreId = padreInput && padreInput.value ? padreInput.value : '';
    input.value = '';
    if (!archivo) {
        return;
    }
    const rechazo = rechazoDeSubidaNube(archivo.size);
    if (rechazo) {
        mostrarErrorNube(rechazo);
        return;
    }
    window.subidaNubeEnCurso = true;
    const valores = {
        nombre: archivo.name,
        contentType: archivo.type || '',
        tamano: String(archivo.size)
    };
    if (padreId) {
        valores.padreId = padreId;
    }
    const contenedor = document.getElementById('nube-container') || document.body;
    solicitarNube('/nube-nexa/subir-url', valores, contenedor, 'none')
        .then((info) => {
            if (!respuestaNubeOk(info)) {
                avisarErrorNube(info);
                return null;
            }
            const datos = JSON.parse(info.xhr.responseText);
            if (!datos || !datos.url || !datos.clave || !datos.contentType) {
                mostrarErrorNube('No se pudo subir el archivo.');
                return null;
            }
            mostrarVeloNube(textoSubidaNube(archivo.name, null));
            return enviarArchivoAR2(datos.url, archivo, datos.contentType, (porcentaje) => {
                mostrarVeloNube(textoSubidaNube(archivo.name, porcentaje));
            }).then(() => datos);
        })
        .then((datos) => {
            if (!datos) {
                return;
            }
            mostrarVeloNube('Guardando...');
            const confirmar = {
                clave: datos.clave,
                nombre: archivo.name,
                tamano: String(archivo.size)
            };
            if (padreId) {
                confirmar.padreId = padreId;
            }
            const area = document.getElementById('nube-content-area') || contenedor;
            return solicitarNube('/nube-nexa/confirmar-subida', confirmar, area, 'outerHTML').then((info) => {
                if (!respuestaNubeOk(info)) {
                    avisarErrorNube(info);
                }
            });
        })
        .catch(() => {
            mostrarErrorNube('No se pudo subir el archivo.');
        })
        .finally(() => {
            window.subidaNubeEnCurso = false;
            ocultarVeloNube();
        });
}

function solicitarNube(url, valores, destino, intercambio) {
    const fuente = document.querySelector('#nube-loading .spinner') || document.body;
    const target = destino || fuente;
    return new Promise((resolve, reject) => {
        let cerrado = false;
        const terminar = (accion, valor) => {
            if (cerrado) {
                return;
            }
            cerrado = true;
            document.removeEventListener('htmx:afterRequest', alTerminar);
            accion(valor);
        };
        const alTerminar = (evt) => {
            const info = evt.detail || {};
            const ruta = info.pathInfo && info.pathInfo.requestPath ? info.pathInfo.requestPath : '';
            if (ruta !== url && !String(ruta).endsWith(url)) {
                return;
            }
            terminar(resolve, info);
        };
        document.addEventListener('htmx:afterRequest', alTerminar);
        htmx.ajax('POST', url, {
            source: fuente,
            target: target,
            swap: intercambio,
            values: valores
        }).catch(() => terminar(reject, new Error('No se pudo completar la operación.')));
    });
}

function enviarArchivoAR2(url, archivo, contentType, alProgreso) {
    return new Promise((resolve, reject) => {
        const xhr = new XMLHttpRequest();
        xhr.open('PUT', url);
        xhr.setRequestHeader('Content-Type', contentType);
        xhr.upload.onprogress = (evt) => {
            if (evt.lengthComputable && evt.total > 0) {
                alProgreso(Math.round((evt.loaded / evt.total) * 100));
            } else {
                alProgreso(null);
            }
        };
        xhr.onload = () => {
            if (xhr.status === 200) {
                resolve();
            } else {
                reject(new Error('estado'));
            }
        };
        xhr.onerror = () => reject(new Error('red'));
        xhr.onabort = () => reject(new Error('abortado'));
        xhr.send(archivo);
    });
}

function textoSubidaNube(nombre, porcentaje) {
    if (porcentaje === null || porcentaje === undefined) {
        return 'Subiendo ' + nombre + '...';
    }
    return 'Subiendo ' + nombre + ' · ' + porcentaje + '%';
}

function mostrarVeloNube(texto) {
    const velo = document.getElementById('nube-loading');
    if (!velo) {
        return;
    }
    const etiqueta = document.getElementById('nube-loading-texto');
    if (etiqueta) {
        etiqueta.textContent = texto;
    }
    velo.classList.add('htmx-request');
    velo.style.opacity = '1';
    velo.style.pointerEvents = 'auto';
}

function ocultarVeloNube() {
    const velo = document.getElementById('nube-loading');
    if (!velo) {
        return;
    }
    velo.classList.remove('htmx-request');
    velo.style.opacity = '';
    velo.style.pointerEvents = '';
    const etiqueta = document.getElementById('nube-loading-texto');
    if (etiqueta) {
        etiqueta.textContent = 'Cargando...';
    }
}

function rechazoDeSubidaNube(tamano) {
    const area = document.getElementById('nube-content-area');
    const maximo = area ? Number(area.dataset.maxBytes) : NaN;
    const disponible = area ? Number(area.dataset.cupoDisponible) : NaN;
    if (Number.isFinite(maximo) && tamano > maximo) {
        return 'El archivo supera el tamaño máximo permitido.';
    }
    if (Number.isFinite(disponible) && tamano > disponible) {
        if (disponible <= 0) {
            return 'No hay espacio disponible. El cupo de 50 GB está lleno.';
        }
        return 'No hay espacio suficiente. Quedan ' + textoTamanoNube(disponible) + ' de 50 GB.';
    }
    return '';
}

function textoTamanoNube(bytes) {
    let valor = bytes;
    const unidades = ['B', 'KB', 'MB', 'GB'];
    let indice = 0;
    while (valor >= 1024 && indice < unidades.length - 1) {
        valor /= 1024;
        indice++;
    }
    const numero = valor >= 10 || valor === Math.round(valor) ? String(Math.round(valor)) : valor.toFixed(1);
    return numero + ' ' + unidades[indice];
}

function mostrarErrorNube(mensaje) {
    document.dispatchEvent(new CustomEvent('nubeError', { detail: { mensaje: mensaje } }));
}

function respuestaNubeOk(info) {
    if (!info || !info.xhr) {
        return false;
    }
    if (typeof info.successful === 'boolean') {
        return info.successful;
    }
    return info.xhr.status >= 200 && info.xhr.status < 300;
}

function avisarErrorNube(info, reserva) {
    if (yaAvisadoNube(info)) {
        return;
    }
    const mensaje = mensajeJsonNube(info);
    mostrarErrorNube(mensaje || reserva || 'No se pudo subir el archivo.');
}

function yaAvisadoNube(info) {
    const xhr = info && info.xhr;
    if (!xhr || !xhr.getResponseHeader) {
        return false;
    }
    const header = xhr.getResponseHeader('HX-Trigger');
    return !!header && header.indexOf('nubeError') !== -1;
}

function mensajeJsonNube(info) {
    const xhr = info && info.xhr;
    if (!xhr || !xhr.responseText) {
        return '';
    }
    const texto = xhr.responseText.trim();
    if (texto.charAt(0) !== '{') {
        return '';
    }
    try {
        const datos = JSON.parse(texto);
        return datos && datos.mensaje ? String(datos.mensaje) : '';
    } catch (error) {
        return '';
    }
}

function cerrarModalDinamicoNube() {
    const modal = document.getElementById('modal-container');
    if (!modal || !modal.classList.contains('show')) {
        return;
    }
    modal.classList.remove('show');
    setTimeout(() => { modal.innerHTML = ''; }, 250);
}

function abrirConfirmacionNube(trigger) {
    window.nubeDeleteRequest = {
        url: trigger.dataset.deleteUrl,
        method: trigger.dataset.deleteMethod || 'DELETE',
        target: trigger.dataset.deleteTarget || '#nube-content-area',
        swap: trigger.dataset.deleteSwap || 'outerHTML'
    };
    const titleEl = document.getElementById('nube-confirm-title');
    const msgEl = document.getElementById('nube-confirm-message');
    const btnEl = document.getElementById('nube-confirm-btn');
    if (titleEl) {
        titleEl.textContent = trigger.dataset.deleteTitle || 'Confirmar eliminación';
    }
    if (msgEl) {
        msgEl.textContent = trigger.dataset.deleteMessage || '¿Deseas eliminar este elemento?';
    }
    if (btnEl) {
        btnEl.textContent = trigger.dataset.deleteConfirmLabel || 'Eliminar';
        btnEl.disabled = false;
    }
    const modal = document.getElementById('nube-confirm-modal');
    if (modal) {
        modal.style.display = 'flex';
    }
}

function cerrarConfirmacionNube() {
    const modal = document.getElementById('nube-confirm-modal');
    if (modal) {
        modal.style.display = 'none';
    }
    window.nubeDeleteRequest = null;
}

function confirmarEliminacionNube() {
    const req = window.nubeDeleteRequest;
    if (!req || !req.url || !req.target) {
        cerrarConfirmacionNube();
        return;
    }
    const btnEl = document.getElementById('nube-confirm-btn');
    if (btnEl) {
        btnEl.disabled = true;
    }
    htmx.ajax(req.method, req.url, { target: req.target, swap: req.swap })
        .finally(() => {
            if (btnEl) {
                btnEl.disabled = false;
            }
            cerrarConfirmacionNube();
        });
}

if (!window.nubeEventsRegistrados) {
    document.addEventListener('nubeError', (event) => {
        const mensaje = event.detail && event.detail.mensaje;
        if (!mensaje) {
            return;
        }
        window.dispatchEvent(new CustomEvent('notify', {
            detail: { type: 'error', message: mensaje }
        }));
    });
    window.nubeEventsRegistrados = true;
}
