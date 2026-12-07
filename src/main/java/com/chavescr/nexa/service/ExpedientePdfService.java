package com.chavescr.nexa.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.chavescr.nexa.entity.Direccion;
import com.chavescr.nexa.entity.Materia;
import com.chavescr.nexa.entity.MatriculaEstudiante;
import com.chavescr.nexa.entity.Usuario;
import com.chavescr.nexa.repository.DireccionRepository;
import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.ColumnText;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfPageEventHelper;
import com.lowagie.text.pdf.PdfWriter;
import com.lowagie.text.pdf.draw.LineSeparator;

@Service
public class ExpedientePdfService {

    private static final Color PRIMARIO = new Color(45, 90, 135);
    private static final Color TITULO = new Color(15, 23, 42);
    private static final Color TEXTO = new Color(30, 41, 59);
    private static final Color SECUNDARIO = new Color(100, 116, 139);
    private static final Color SUAVE = new Color(148, 163, 184);
    private static final Color LINEA = new Color(226, 232, 240);

    private static final DateTimeFormatter FORMATO_FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FORMATO_FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private final PersonalService personalService;
    private final MatriculaEstudianteService matriculaEstudianteService;
    private final EstudiantePeriodoService estudiantePeriodoService;
    private final DireccionRepository direccionRepository;

    public ExpedientePdfService(PersonalService personalService,
            MatriculaEstudianteService matriculaEstudianteService,
            EstudiantePeriodoService estudiantePeriodoService,
            DireccionRepository direccionRepository) {
        this.personalService = personalService;
        this.matriculaEstudianteService = matriculaEstudianteService;
        this.estudiantePeriodoService = estudiantePeriodoService;
        this.direccionRepository = direccionRepository;
    }

    public record PdfGenerado(byte[] contenido, String nombreArchivo) {
    }

    private record Campo(String etiqueta, String valor, boolean anchoCompleto) {
        Campo(String etiqueta, String valor) {
            this(etiqueta, valor, false);
        }
    }

    private static class Datos {
        String nombreCompleto;
        String primerNombre;
        String segundoNombre;
        String primerApellido;
        String segundoApellido;
        String cedula;
        String email;
        String usuario;
        String telefono;
        String genero;
        String nacionalidad;
        String provincia;
        String canton;
        String distrito;
        String direccionExacta;
        String aproboPruebaEstandarizada;
        String centroProcedencia;
        String enfermedad;
        String medicamentos;
        String numeroPoliza;
        String periodoTexto;
        String seccionTexto;
        String subtitulo;
        Integer gradoEfectivo;
        LocalDate fechaNacimiento;
        LocalDate polizaRige;
        LocalDate polizaVence;
        Boolean activo;
        Boolean esPlanNacional;
        Boolean autorizaUsoImagen;
        Boolean poseeApoyoCurricular;
        Boolean becado;
        List<Materia> materiasEspeciales = List.of();
        List<Usuario> padres = List.of();
        List<MatriculaEstudiante> historial = List.of();
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PdfGenerado generarPdfExpediente(Long direccionId, Long estudianteId) {
        Usuario e = personalService.obtenerPorId(direccionId, estudianteId);
        Datos d = new Datos();
        d.nombreCompleto = e.getNombre();
        d.primerNombre = textoONulo(e.getPrimerNombre());
        d.segundoNombre = textoONulo(e.getSegundoNombre());
        d.primerApellido = textoONulo(e.getPrimerApellido());
        d.segundoApellido = textoONulo(e.getSegundoApellido());
        if (d.primerNombre == null && e.getNombre() != null) {
            String[] partes = PersonalService.descomponerNombre(e.getNombre());
            d.primerNombre = partes[0];
            d.segundoNombre = partes[1];
            d.primerApellido = partes[2];
            d.segundoApellido = partes[3];
        }
        d.cedula = e.getCedula();
        d.email = e.getEmail();
        d.usuario = e.getUsuario();
        d.telefono = e.getTelefono();
        d.genero = e.getGenero();
        d.nacionalidad = e.getNacionalidad();
        d.provincia = e.getProvincia();
        d.canton = e.getCanton();
        d.distrito = e.getDistrito();
        d.direccionExacta = e.getDireccionExacta();
        d.aproboPruebaEstandarizada = e.getAproboPruebaEstandarizada();
        d.centroProcedencia = e.getCentroProcedencia();
        d.enfermedad = e.getEnfermedad();
        d.medicamentos = e.getMedicamentos();
        d.numeroPoliza = e.getNumeroPoliza();
        d.periodoTexto = estudiantePeriodoService.texto(direccionId, estudianteId);
        d.seccionTexto = e.getNivelAcademico() != null ? e.getNivelAcademico().getNombreCompleto() : null;
        d.subtitulo = Boolean.TRUE.equals(e.getActivo()) ? "Expediente activo" : "Expediente inactivo";
        d.gradoEfectivo = e.getGradoIngreso() != null ? e.getGradoIngreso()
                : (e.getNivelAcademico() != null ? e.getNivelAcademico().getGrado() : null);
        d.fechaNacimiento = e.getFechaNacimiento();
        d.polizaRige = e.getPolizaRige();
        d.polizaVence = e.getPolizaVence();
        d.activo = e.getActivo();
        d.esPlanNacional = e.getEsPlanNacional();
        d.autorizaUsoImagen = e.getAutorizaUsoImagen();
        d.poseeApoyoCurricular = e.getPoseeApoyoCurricular();
        d.becado = e.getBecado();
        d.materiasEspeciales = personalService.listarMateriasEspecialesDeEstudiante(direccionId, estudianteId);
        d.padres = personalService.listarPadresDe(direccionId, estudianteId);
        d.historial = matriculaEstudianteService.listarHistorialEstudiante(direccionId, estudianteId);
        return generar(direccionId, d);
    }

    @Transactional(readOnly = true, rollbackFor = Exception.class)
    public PdfGenerado generarPdfMatricula(Long direccionId, Long matriculaId) {
        MatriculaEstudiante m = matriculaEstudianteService.obtenerAbierto(direccionId, matriculaId);
        Datos d = new Datos();
        d.nombreCompleto = m.getNombre();
        d.primerNombre = textoONulo(m.getPrimerNombre());
        d.segundoNombre = textoONulo(m.getSegundoNombre());
        d.primerApellido = textoONulo(m.getPrimerApellido());
        d.segundoApellido = textoONulo(m.getSegundoApellido());
        if (d.primerNombre == null && m.getNombre() != null) {
            String[] partes = PersonalService.descomponerNombre(m.getNombre());
            d.primerNombre = partes[0];
            d.segundoNombre = partes[1];
            d.primerApellido = partes[2];
            d.segundoApellido = partes[3];
        }
        d.cedula = m.getCedula();
        d.email = m.getEmail();
        d.usuario = m.getUsuario();
        d.telefono = m.getTelefono();
        d.genero = m.getGenero();
        d.nacionalidad = m.getNacionalidad();
        d.provincia = m.getProvincia();
        d.canton = m.getCanton();
        d.distrito = m.getDistrito();
        d.direccionExacta = m.getDireccionExacta();
        d.aproboPruebaEstandarizada = m.getAproboPruebaEstandarizada();
        d.centroProcedencia = m.getCentroProcedencia();
        d.enfermedad = m.getEnfermedad();
        d.medicamentos = m.getMedicamentos();
        d.numeroPoliza = m.getNumeroPoliza();
        d.periodoTexto = m.getAnioMatricula() != null ? String.valueOf(m.getAnioMatricula()) : null;
        d.seccionTexto = m.getNivelAcademico() != null ? m.getNivelAcademico().getNombreCompleto() : null;
        String tipo = m.esPrematriculaCompleta() ? "Prematrícula"
                : (m.esBorradorPrematricula() ? "Prematrícula en borrador" : "Matrícula en borrador");
        d.subtitulo = tipo + (m.esRenovacion() ? " · Renovación de expediente" : "")
                + " · " + (Boolean.TRUE.equals(m.getActivo()) ? "Activo" : "Inactivo");
        d.gradoEfectivo = m.getGradoIngreso() != null ? m.getGradoIngreso()
                : (m.getNivelAcademico() != null ? m.getNivelAcademico().getGrado() : null);
        d.fechaNacimiento = m.getFechaNacimiento();
        d.polizaRige = m.getPolizaRige();
        d.polizaVence = m.getPolizaVence();
        d.activo = m.getActivo();
        d.esPlanNacional = m.getEsPlanNacional();
        d.autorizaUsoImagen = m.getAutorizaUsoImagen();
        d.poseeApoyoCurricular = m.getPoseeApoyoCurricular();
        d.becado = m.getBecado();
        d.materiasEspeciales = matriculaEstudianteService.listarMateriasEspecialesDe(direccionId, matriculaId);
        d.padres = matriculaEstudianteService.listarPadresDe(direccionId, matriculaId);
        d.historial = m.getEstudiante() != null
                ? matriculaEstudianteService.listarHistorialEstudiante(direccionId, m.getEstudiante().getId())
                : List.of();
        return generar(direccionId, d);
    }

    private PdfGenerado generar(Long direccionId, Datos d) {
        LocalDateTime ahora = LocalDateTime.now();
        String nombreArchivo = construirNombreArchivo(d, ahora);
        Direccion direccion = direccionRepository.findByIdWithInstitucion(direccionId).orElse(null);
        byte[] contenido = renderizar(d, direccion, ahora);
        return new PdfGenerado(contenido, nombreArchivo);
    }

    static String construirNombreArchivo(Datos d, LocalDateTime fecha) {
        List<String> partes = new ArrayList<>();
        agregarParteArchivo(partes, d.primerNombre);
        agregarParteArchivo(partes, d.segundoNombre);
        agregarParteArchivo(partes, d.primerApellido);
        agregarParteArchivo(partes, d.segundoApellido);
        if (partes.isEmpty()) {
            agregarParteArchivo(partes, d.nombreCompleto);
        }
        String nombre = partes.isEmpty() ? "estudiante" : String.join("_", partes);
        return String.format(Locale.ROOT, "expediente_%s_%02d_%02d_%04d_%02d_%02d_%02d.pdf",
                nombre, fecha.getDayOfMonth(), fecha.getMonthValue(), fecha.getYear(),
                fecha.getHour(), fecha.getMinute(), fecha.getSecond());
    }

    private static void agregarParteArchivo(List<String> partes, String valor) {
        if (valor == null || valor.isBlank()) {
            return;
        }
        for (String token : valor.trim().split("\\s+")) {
            String limpio = limpiarParaArchivo(token);
            if (!limpio.isEmpty()) {
                partes.add(limpio);
            }
        }
    }

    private static String limpiarParaArchivo(String valor) {
        String sinAcentos = Normalizer.normalize(valor, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        return sinAcentos.replaceAll("[^A-Za-z0-9]", "");
    }

    private byte[] renderizar(Datos d, Direccion direccion, LocalDateTime ahora) {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Document documento = new Document(PageSize.A4, 50, 50, 45, 50);
        try {
            PdfWriter writer = PdfWriter.getInstance(documento, salida);
            writer.setPageEvent(new PiePagina(ahora));
            documento.open();

            Font fuenteInstitucion = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8, PRIMARIO);
            Font fuenteNombre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 19, TITULO);
            Font fuenteSubtitulo = FontFactory.getFont(FontFactory.HELVETICA, 9, SECUNDARIO);
            Font fuenteGenerado = FontFactory.getFont(FontFactory.HELVETICA, 7.5f, SUAVE);

            if (direccion != null) {
                Paragraph institucion = new Paragraph(texto(direccion.getPresentacion()), fuenteInstitucion);
                institucion.setSpacingAfter(1);
                documento.add(institucion);
                if (direccion.getNombre() != null && direccion.getInstitucion() != null
                        && !direccion.getNombre().equals(direccion.getPresentacion())) {
                    Paragraph sede = new Paragraph(texto(direccion.getNombre()), fuenteGenerado);
                    sede.setSpacingAfter(6);
                    documento.add(sede);
                }
            }

            Paragraph nombre = new Paragraph(texto(d.nombreCompleto), fuenteNombre);
            nombre.setLeading(22);
            nombre.setSpacingAfter(2);
            documento.add(nombre);

            Paragraph subtitulo = new Paragraph(texto(d.subtitulo), fuenteSubtitulo);
            subtitulo.setSpacingAfter(1);
            documento.add(subtitulo);

            Paragraph generado = new Paragraph("Generado el " + ahora.format(FORMATO_FECHA_HORA), fuenteGenerado);
            generado.setSpacingAfter(8);
            documento.add(generado);

            documento.add(new LineSeparator(0.5f, 100f, LINEA, Element.ALIGN_CENTER, 0));

            agregarSeccion(documento, "Datos personales y cuenta", List.of(
                    new Campo("Primer nombre", d.primerNombre),
                    new Campo("Segundo nombre", d.segundoNombre),
                    new Campo("Primer apellido", d.primerApellido),
                    new Campo("Segundo apellido", d.segundoApellido),
                    new Campo("Cédula", d.cedula),
                    new Campo("Período (Año)", d.periodoTexto),
                    new Campo("Fecha de nacimiento", fecha(d.fechaNacimiento)),
                    new Campo("Género", d.genero),
                    new Campo("Nacionalidad", d.nacionalidad),
                    new Campo("Número celular", d.telefono),
                    new Campo("Correo electrónico", d.email, true),
                    new Campo("Usuario", d.usuario),
                    new Campo("Estado", d.activo == null ? null : (d.activo ? "Activo" : "Inactivo"))));

            agregarSeccion(documento, "Ubicación", List.of(
                    new Campo("Provincia", d.provincia),
                    new Campo("Cantón", d.canton),
                    new Campo("Distrito", d.distrito),
                    new Campo("Dirección exacta", d.direccionExacta, true)));

            agregarSeccion(documento, "Información académica", List.of(
                    new Campo("Nivel al que ingresará", d.gradoEfectivo != null ? d.gradoEfectivo + "°" : null),
                    new Campo("Sección", d.seccionTexto),
                    new Campo("¿Aprobó prueba estandarizada?", d.aproboPruebaEstandarizada),
                    new Campo("¿Es plan nacional?", siNo(d.esPlanNacional)),
                    new Campo("Centro educativo de procedencia", d.centroProcedencia, true),
                    new Campo("Materias especiales", materiasTexto(d.materiasEspeciales), true)));

            agregarSeccion(documento, "Información adicional y salud", List.of(
                    new Campo("Autorizo el uso de imagen", siNo(d.autorizaUsoImagen)),
                    new Campo("Posee apoyo curricular (adecuación)", siNo(d.poseeApoyoCurricular)),
                    new Campo("Becado", siNo(d.becado), true),
                    new Campo("¿Padece alguna enfermedad? Indique cuál", d.enfermedad, true),
                    new Campo("Medicamentos", d.medicamentos, true)));

            agregarSeccion(documento, "Datos opcionales de póliza", List.of(
                    new Campo("N° de póliza", d.numeroPoliza, true),
                    new Campo("Rige", fecha(d.polizaRige)),
                    new Campo("Vence", fecha(d.polizaVence))));

            if (d.historial != null && !d.historial.isEmpty()) {
                agregarHistorial(documento, d.historial);
            }

            agregarPadres(documento, d.padres);

            documento.close();
            return salida.toByteArray();
        } catch (Exception e) {
            throw new IllegalArgumentException("No se pudo generar el PDF del expediente.");
        }
    }

    private void agregarSeccion(Document documento, String titulo, List<Campo> campos) throws Exception {
        Font fuenteTitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, PRIMARIO);
        Paragraph encabezado = new Paragraph(titulo.toUpperCase(Locale.forLanguageTag("es")), fuenteTitulo);
        encabezado.setSpacingBefore(14);
        encabezado.setSpacingAfter(5);
        encabezado.setKeepTogether(true);
        documento.add(encabezado);

        Font fuenteEtiqueta = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7, SECUNDARIO);
        Font fuenteValor = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, TEXTO);

        int i = 0;
        while (i < campos.size()) {
            Campo actual = campos.get(i);
            if (actual.anchoCompleto()) {
                PdfPTable tabla = new PdfPTable(1);
                tabla.setWidthPercentage(100);
                tabla.addCell(celdaCampo(actual, fuenteEtiqueta, fuenteValor));
                tabla.setSpacingAfter(1);
                documento.add(tabla);
                i++;
                continue;
            }
            PdfPTable tabla = new PdfPTable(2);
            tabla.setWidthPercentage(100);
            tabla.setWidths(new float[] { 1f, 1f });
            tabla.addCell(celdaCampo(actual, fuenteEtiqueta, fuenteValor));
            if (i + 1 < campos.size() && !campos.get(i + 1).anchoCompleto()) {
                tabla.addCell(celdaCampo(campos.get(i + 1), fuenteEtiqueta, fuenteValor));
                i += 2;
            } else {
                PdfPCell vacia = new PdfPCell();
                vacia.setBorder(Rectangle.NO_BORDER);
                tabla.addCell(vacia);
                i++;
            }
            tabla.setSpacingAfter(1);
            documento.add(tabla);
        }
    }

    private PdfPCell celdaCampo(Campo campo, Font fuenteEtiqueta, Font fuenteValor) {
        PdfPCell celda = new PdfPCell();
        celda.setBorder(Rectangle.NO_BORDER);
        celda.setPaddingTop(2);
        celda.setPaddingBottom(5);
        celda.setPaddingLeft(0);
        celda.setPaddingRight(14);
        Paragraph etiqueta = new Paragraph(campo.etiqueta(), fuenteEtiqueta);
        etiqueta.setLeading(9);
        etiqueta.setSpacingAfter(1);
        Paragraph valor = new Paragraph(texto(campo.valor()), fuenteValor);
        valor.setLeading(12);
        celda.addElement(etiqueta);
        celda.addElement(valor);
        return celda;
    }

    private void agregarHistorial(Document documento, List<MatriculaEstudiante> historial) throws Exception {
        Font fuenteTitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, PRIMARIO);
        Paragraph encabezado = new Paragraph("HISTORIAL DE MATRÍCULAS", fuenteTitulo);
        encabezado.setSpacingBefore(14);
        encabezado.setSpacingAfter(5);
        documento.add(encabezado);

        Font fuenteEncabezado = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 7, SECUNDARIO);
        Font fuenteValor = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, TEXTO);
        PdfPTable tabla = new PdfPTable(5);
        tabla.setWidthPercentage(100);
        tabla.setWidths(new float[] { 1f, 1.4f, 1f, 1f, 1.4f });
        for (String col : List.of("Período", "Sección", "Beca", "Apoyo", "Póliza")) {
            tabla.addCell(celdaTexto(col, fuenteEncabezado));
        }
        for (MatriculaEstudiante h : historial) {
            tabla.addCell(celdaTexto(h.getAnioMatricula() != null ? String.valueOf(h.getAnioMatricula()) : null, fuenteValor));
            tabla.addCell(celdaTexto(h.getNivelAcademico() != null ? h.getNivelAcademico().getNombreCompleto()
                    : (h.getGradoIngreso() != null ? h.getGradoIngreso() + "°" : null), fuenteValor));
            tabla.addCell(celdaTexto(siNo(h.getBecado()), fuenteValor));
            tabla.addCell(celdaTexto(siNo(h.getPoseeApoyoCurricular()), fuenteValor));
            tabla.addCell(celdaTexto(h.getNumeroPoliza(), fuenteValor));
        }
        documento.add(tabla);
    }

    private void agregarPadres(Document documento, List<Usuario> padres) throws Exception {
        Font fuenteTitulo = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 8.5f, PRIMARIO);
        String titulo = "PADRES / ENCARGADOS" + (padres != null ? " (" + padres.size() + ")" : "");
        Paragraph encabezado = new Paragraph(titulo, fuenteTitulo);
        encabezado.setSpacingBefore(14);
        encabezado.setSpacingAfter(5);
        documento.add(encabezado);

        Font fuenteNombre = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, TEXTO);
        Font fuenteDetalle = FontFactory.getFont(FontFactory.HELVETICA, 8.5f, SECUNDARIO);

        if (padres == null || padres.isEmpty()) {
            Paragraph vacio = new Paragraph("No hay padres o encargados vinculados.", fuenteDetalle);
            documento.add(vacio);
            return;
        }
        for (Usuario padre : padres) {
            Paragraph nombrePadre = new Paragraph(texto(padre.getNombre()), fuenteNombre);
            nombrePadre.setSpacingBefore(4);
            nombrePadre.setSpacingAfter(1);
            documento.add(nombrePadre);

            List<String> detalles = new ArrayList<>();
            if (padre.getCedula() != null && !padre.getCedula().isBlank()) {
                detalles.add("Cédula: " + padre.getCedula().trim());
            }
            if (padre.getEmail() != null && !padre.getEmail().isBlank()) {
                detalles.add("Correo: " + padre.getEmail().trim());
            }
            padre.getTelefonosVisibles().forEach(t -> {
                String etiqueta = t.getEtiqueta() != null && !t.getEtiqueta().isBlank() ? t.getEtiqueta().trim() : "Celular";
                detalles.add(etiqueta + ": " + texto(t.getNumero()));
            });
            if (detalles.isEmpty()) {
                detalles.add("Sin datos de contacto registrados.");
            }
            Paragraph detalle = new Paragraph(String.join("  ·  ", detalles), fuenteDetalle);
            detalle.setLeading(11);
            detalle.setSpacingAfter(4);
            documento.add(detalle);
        }
    }

    private PdfPCell celdaTexto(String valor, Font fuente) {
        PdfPCell celda = new PdfPCell(new Phrase(texto(valor), fuente));
        celda.setBorder(Rectangle.NO_BORDER);
        celda.setPaddingTop(2);
        celda.setPaddingBottom(4);
        celda.setPaddingLeft(0);
        celda.setPaddingRight(10);
        return celda;
    }

    private static String materiasTexto(List<Materia> materias) {
        if (materias == null || materias.isEmpty()) {
            return "Sin materias especiales asignadas";
        }
        List<String> nombres = new ArrayList<>();
        for (Materia m : materias) {
            if (m.getNombre() != null && !m.getNombre().isBlank()) {
                nombres.add(m.getNombre().trim());
            }
        }
        return nombres.isEmpty() ? "Sin materias especiales asignadas" : String.join(", ", nombres);
    }

    private static String texto(String valor) {
        return valor == null || valor.isBlank() ? "—" : valor.trim();
    }

    private static String textoONulo(String valor) {
        return valor == null || valor.isBlank() ? null : valor.trim();
    }

    private static String fecha(LocalDate fecha) {
        return fecha == null ? null : fecha.format(FORMATO_FECHA);
    }

    private static String siNo(Boolean valor) {
        return valor == null ? null : (valor ? "Sí" : "No");
    }

    private static class PiePagina extends PdfPageEventHelper {
        private final LocalDateTime ahora;

        PiePagina(LocalDateTime ahora) {
            this.ahora = ahora;
        }

        @Override
        public void onEndPage(PdfWriter writer, Document document) {
            Font fuente = FontFactory.getFont(FontFactory.HELVETICA, 7, SUAVE);
            String textoPie = "Expediente generado por Nexa · " + ahora.format(FORMATO_FECHA_HORA)
                    + " · Página " + writer.getPageNumber();
            ColumnText.showTextAligned(writer.getDirectContent(), Element.ALIGN_CENTER,
                    new Phrase(textoPie, fuente), document.getPageSize().getWidth() / 2, 24, 0);
        }
    }
}
