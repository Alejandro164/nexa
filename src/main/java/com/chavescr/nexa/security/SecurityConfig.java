package com.chavescr.nexa.security;

import java.io.IOException;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.session.HttpSessionEventPublisher;

import com.chavescr.nexa.entity.AccionAcceso;
import com.chavescr.nexa.entity.ResultadoAcceso;
import com.chavescr.nexa.service.RegistroAccesoService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    // Los authorities ya incluyen el prefijo "ROLE_" (ver Usuario/CustomUserDetails), por eso se usa
    // hasAuthority/hasAnyAuthority en vez de hasRole (que agregaría el prefijo por segunda vez).
    private static final String ADMIN = "ROLE_ADMIN";
    private static final String DIRECTOR = "ROLE_DIRECTOR";
    private static final String DOCENTE = "ROLE_DOCENTE";
    private static final String PADRE = "ROLE_PADRE";
    private static final String ESTUDIANTE = "ROLE_ESTUDIANTE";
    private static final String SYSTEM_CONFIG = "ROLE_SYSTEM_CONFIG";

    private final UserDetailsServiceImpl userDetailsService;
    private final LoginSuccessHandler loginSuccessHandler;
    private final LoginFailureHandler loginFailureHandler;
    private final PasswordEncoder passwordEncoder;
    private final RegistroAccesoService registroAccesoService;

    public SecurityConfig(UserDetailsServiceImpl userDetailsService, LoginSuccessHandler loginSuccessHandler,
            LoginFailureHandler loginFailureHandler, PasswordEncoder passwordEncoder,
            RegistroAccesoService registroAccesoService) {
        this.userDetailsService = userDetailsService;
        this.loginSuccessHandler = loginSuccessHandler;
        this.loginFailureHandler = loginFailureHandler;
        this.passwordEncoder = passwordEncoder;
        this.registroAccesoService = registroAccesoService;
    }

    @Bean
    public DaoAuthenticationProvider authenticationProvider() {
        // Spring Security 6: UserDetailsService va en el constructor
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return provider;
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        // Cache de solicitudes: ignorar /login para que no redirija al login
        // tras hacer logout y volver con el botón atrás
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setMatchingRequestParameterName(null);

        http
                .authenticationProvider(authenticationProvider())
                .requestCache(cache -> cache.requestCache(requestCache))
                // Headers: impedir que el browser cachee páginas protegidas
                .headers(headers -> headers
                        .cacheControl(cache -> {
                        }) // emite Cache-Control: no-cache, no-store, must-revalidate
                        .frameOptions(frame -> frame.sameOrigin()))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, exception) -> redirectToLogin(request, response))
                        .accessDeniedHandler((request, response, exception) -> handleAccessDenied(request, response)))
                .sessionManagement(session -> session
                        .sessionFixation().migrateSession()
                        .maximumSessions(1))

                .authorizeHttpRequests(auth -> auth
                        // Recursos públicos
                        .requestMatchers("/login", "/css/**", "/js/**", "/images/**", "/data/**").permitAll()
                        .requestMatchers("/manifest.webmanifest", "/sw.js").permitAll()

                        // ── Administración: Config. Académica e Institucional para ADMIN y DIRECTOR.
                        //    Configuración, Usuarios, Seguridad e Instituciones solo para System Config. ──
                        .requestMatchers("/configuracion-academica/**", "/grupos-por-area/**",
                                "/configuracion-institucional/**")
                                .hasAnyAuthority(ADMIN, DIRECTOR)
                        .requestMatchers("/configuracion", "/configuracion/**", "/usuarios", "/usuarios/**",
                                "/seguridad", "/seguridad/**", "/direcciones", "/direcciones/**")
                                .hasAuthority(SYSTEM_CONFIG)
                        .requestMatchers("/componentes").hasAuthority(ADMIN)

                        // ── Personal: Solicitudes de Padres también la ve DOCENTE; el resto no ──
                        .requestMatchers("/personal/solicitudes/**").hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)
                        .requestMatchers("/personal/**").hasAnyAuthority(ADMIN, DIRECTOR)

                        // ── Agenda: calendario abierto a todos; reuniones entre familia y staff;
                        //    crear actividad ya reforzado a DIRECTOR/ADMIN;
                        //    el resto (tareas, recordatorios, planes de trabajo) es herramienta interna de staff ──
                        .requestMatchers(HttpMethod.GET, "/agenda", "/agenda/calendario/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, PADRE, ESTUDIANTE)
                        .requestMatchers("/agenda/reuniones", "/agenda/reuniones/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, PADRE)
                        .requestMatchers("/agenda/actividad/**").hasAnyAuthority(ADMIN, DIRECTOR)
                        .requestMatchers(HttpMethod.GET, "/agenda/plan-trabajo/{id}/detalle")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)
                        .requestMatchers("/agenda/**").hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)

                        // ── Nube Nexa: acceso y operaciones gobernados dinámicamente por NubePermisoService
                        //    según la matriz por rol de cada dirección (inicialmente solo ADMIN y DIRECTOR). ──
                        .requestMatchers("/nube-nexa", "/nube-nexa/**", "/archivos/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)
                        .requestMatchers("/rendimiento-academico/**")
                        .hasAnyAuthority(ADMIN, ESTUDIANTE, PADRE)

                        // ── Estudiantes: lectura para staff, edición solo ADMIN/DIRECTOR ──
                        .requestMatchers(HttpMethod.GET, "/estudiantes/familiares")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)
                        .requestMatchers("/estudiantes/familiares/**").hasAnyAuthority(ADMIN, DIRECTOR)
                        .requestMatchers(HttpMethod.GET, "/estudiantes/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)
                        .requestMatchers("/estudiantes/**").hasAnyAuthority(ADMIN, DIRECTOR)

                        // ── Apelaciones y Ampliación: bandeja del staff. Padre y estudiante no entran ni por URL. ──
                        .requestMatchers("/apelaciones", "/apelaciones/**", "/ampliacion", "/ampliacion/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)

                        // ── Impresiones: la cola de imprimir es del director y el administrador.
                        //    Solicitudes las usa también docente, estudiante y padre. ──
                        .requestMatchers("/impresiones/imprimir", "/impresiones/imprimir/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR)
                        .requestMatchers("/impresiones", "/impresiones/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)

                        // ── Comedor: consulta del menú y del registro para la comunidad escolar ──
                        .requestMatchers("/comedor", "/comedor/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)

                        // ── Control de acceso: portería de la institución, solo administrador y director ──
                        .requestMatchers("/control-de-acceso", "/control-de-acceso/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR)

                        // ── Entregas académicas: la dirección define y revisa; el docente solo presenta lo suyo ──
                        .requestMatchers("/entregas-academicas/mantenimiento", "/entregas-academicas/mantenimiento/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR)

                        // ── Resto de módulos operativos: abiertos a todo el staff (ADMIN/DIRECTOR/DOCENTE) ──
                        .requestMatchers("/docentes/**", "/gestion-academica/**",
                                "/gestion-especial/**", "/evaluacion-academica/**", "/conducta/**", "/notas/**",
                                "/entregas-academicas/**",
                                "/reportes/**", "/contacto/**", "/mis-cursos/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)

                        // ── Solo gestión (ADMIN/DIRECTOR), no docente ──
                        .requestMatchers("/coordinacion-academica/**", "/archivo-graduados/**", "/oficios/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR)

                        // ── Classroom: docentes y estudiantes de cada clase; ADMIN/DIRECTOR en solo lectura.
                        //    La pertenencia a cada clase la valida ClassroomService ──
                        .requestMatchers(HttpMethod.GET, "/classroom/clase/*/publicacion/*/comentarios")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)
                        .requestMatchers(HttpMethod.POST, "/classroom/clase/*/publicacion/*/me-gusta")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE)
                        .requestMatchers(HttpMethod.GET, "/classroom/clase/*/personas/*",
                                "/classroom/clase/*/tarea/*/revision/*")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)
                        .requestMatchers(HttpMethod.GET, "/classroom/clase/*/material/*", "/classroom/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)
                        .requestMatchers("/classroom/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE)

                        // ── Horario: consulta de la semana. El alcance (propio, hijos o toda la
                        //    dirección) lo aplica HorarioConsultaService ──
                        .requestMatchers("/horario/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, ESTUDIANTE, PADRE)

                        .requestMatchers("/horario-periferica/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE)

                        // ── Chat: visible para todos los roles (declarado explícito) ──
                        .requestMatchers(HttpMethod.GET, "/comunicacion/ws",
                                "/comunicacion/mensajeria/contador",
                                "/comunicacion/mensajeria/recientes",
                                "/comunicacion/mensajeria/mensaje/*/reacciones")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, PADRE, ESTUDIANTE)
                        .requestMatchers("/comunicacion/**")
                        .hasAnyAuthority(ADMIN, DIRECTOR, DOCENTE, PADRE, ESTUDIANTE)

                        // Preferencias de la cuenta: solo quien tiene System Config.
                        .requestMatchers("/configuracion-cuenta", "/configuracion-cuenta/**")
                        .hasAuthority(SYSTEM_CONFIG)

                        // Chat de Inicio: entra quien ya entra a Inicio. El alcance lo decide el servicio.
                        .requestMatchers("/inicio/chat", "/inicio/chat/**").authenticated()
                        .requestMatchers("/inicio/familia").hasAnyAuthority(PADRE, ESTUDIANTE)

                        // Todo lo demás (inicio, perfil, login, logout, etc.)
                        // requiere solo estar autenticado, sin distinción de rol
                        .anyRequest().authenticated())
                .formLogin(form -> form
                        .loginPage("/login") // Nuestra página de login personalizada
                        .loginProcessingUrl("/login") // Spring Security procesa el POST aquí
                        .successHandler(loginSuccessHandler) // JSON si es AJAX, redirect si no
                        .failureHandler(loginFailureHandler)
                        .usernameParameter("email") // Campo del formulario (acepta email/usuario/cédula)
                        .passwordParameter("password")
                        .permitAll())
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        // LogoutHandler (no LogoutSuccessHandler): corre ANTES de invalidar la sesión,
                        // así todavía hay Authentication disponible para saber quién cerró sesión.
                        .addLogoutHandler((request, response, authentication) -> {
                            if (authentication != null && authentication.getPrincipal() instanceof CustomUserDetails usuario) {
                                String identificador = usuario.getEmail() != null ? usuario.getEmail() : usuario.getUsername();
                                registroAccesoService.registrar(identificador,
                                        RegistroAccesoService.resolverIp(request), AccionAcceso.LOGOUT,
                                        ResultadoAcceso.EXITOSO);
                            }
                        })
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .clearAuthentication(true)
                        .deleteCookies("JSESSIONID", "SESSION", "XSRF-TOKEN")
                        .permitAll());

        return http.build();
    }

    private static void redirectToLogin(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        boolean esHtmx = "true".equalsIgnoreCase(request.getHeader("HX-Request"));
        boolean sesionExpirada = request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid();
        String loginUrl = request.getContextPath() + (esHtmx || sesionExpirada ? "/login?expired" : "/login");

        if (esHtmx) {
            response.setHeader("HX-Redirect", loginUrl);
            response.setHeader("Cache-Control", "no-store");
            response.setStatus(HttpServletResponse.SC_OK);
            return;
        }

        response.sendRedirect(loginUrl);
    }

    private static void handleAccessDenied(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        // En navegación htmx un 403 normal no se puede "mostrar" dentro del fragmento que se esperaba
        // reemplazar, así que se fuerza una recarga completa a /inicio (igual que redirectToLogin).
        if ("true".equalsIgnoreCase(request.getHeader("HX-Request"))) {
            response.setHeader("HX-Redirect", request.getContextPath() + "/inicio");
            response.setHeader("Cache-Control", "no-store");
            response.setStatus(HttpServletResponse.SC_OK);
            return;
        }

        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
