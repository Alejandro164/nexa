package com.chavescr.nexa.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Plantilla de carga de matrículas y lectura del mismo archivo.
 * La hoja que se importa se llama Estudiantes. La columna Errores, si viene, se ignora.
 */
public final class CargaEstudiantesExcel {

    public static final int MAX_FILAS = 500;
    public static final String HOJA = "Estudiantes";
    public static final String COLUMNA_ERRORES = "Errores";

    public static final String PRIMER_NOMBRE = "primerNombre";
    public static final String SEGUNDO_NOMBRE = "segundoNombre";
    public static final String PRIMER_APELLIDO = "primerApellido";
    public static final String SEGUNDO_APELLIDO = "segundoApellido";
    public static final String CEDULA = "cedula";
    public static final String PERIODO = "periodo";
    public static final String FECHA_NACIMIENTO = "fechaNacimiento";
    public static final String GENERO = "genero";
    public static final String NACIONALIDAD = "nacionalidad";
    public static final String CELULAR = "celular";
    public static final String CORREO = "correo";
    public static final String USUARIO = "usuario";
    public static final String CONTRASENA = "contrasena";
    public static final String PROVINCIA = "provincia";
    public static final String CANTON = "canton";
    public static final String DISTRITO = "distrito";
    public static final String DIRECCION = "direccion";
    public static final String NIVEL = "nivel";
    public static final String SECCION = "seccion";
    public static final String PRUEBA = "prueba";
    public static final String PLAN_NACIONAL = "planNacional";
    public static final String CENTRO = "centro";
    public static final String IMAGEN = "imagen";
    public static final String APOYO = "apoyo";
    public static final String BECADO = "becado";
    public static final String ENFERMEDAD = "enfermedad";
    public static final String MEDICAMENTOS = "medicamentos";
    public static final String POLIZA = "poliza";
    public static final String POLIZA_RIGE = "polizaRige";
    public static final String POLIZA_VENCE = "polizaVence";
    public static final String ENC1_NOMBRE = "enc1Nombre";
    public static final String ENC1_CEDULA = "enc1Cedula";
    public static final String ENC1_CORREO = "enc1Correo";
    public static final String ENC1_USUARIO = "enc1Usuario";
    public static final String ENC1_CONTRASENA = "enc1Contrasena";
    public static final String ENC1_TELEFONO = "enc1Telefono";
    public static final String ENC1_TIPO = "enc1Tipo";
    public static final String ENC2_NOMBRE = "enc2Nombre";
    public static final String ENC2_CEDULA = "enc2Cedula";
    public static final String ENC2_CORREO = "enc2Correo";
    public static final String ENC2_USUARIO = "enc2Usuario";
    public static final String ENC2_CONTRASENA = "enc2Contrasena";
    public static final String ENC2_TELEFONO = "enc2Telefono";
    public static final String ENC2_TIPO = "enc2Tipo";

    private static final List<Columna> COLUMNAS = List.of(
            new Columna(PRIMER_NOMBRE, "Primer nombre *"),
            new Columna(SEGUNDO_NOMBRE, "Segundo nombre"),
            new Columna(PRIMER_APELLIDO, "Primer apellido *"),
            new Columna(SEGUNDO_APELLIDO, "Segundo apellido"),
            new Columna(CEDULA, "Cédula *"),
            new Columna(PERIODO, "Período *"),
            new Columna(FECHA_NACIMIENTO, "Fecha de nacimiento"),
            new Columna(GENERO, "Género"),
            new Columna(NACIONALIDAD, "Nacionalidad"),
            new Columna(CELULAR, "Celular"),
            new Columna(CORREO, "Correo"),
            new Columna(USUARIO, "Usuario"),
            new Columna(CONTRASENA, "Contraseña"),
            new Columna(PROVINCIA, "Provincia"),
            new Columna(CANTON, "Cantón"),
            new Columna(DISTRITO, "Distrito"),
            new Columna(DIRECCION, "Dirección exacta"),
            new Columna(NIVEL, "Nivel"),
            new Columna(SECCION, "Sección"),
            new Columna(PRUEBA, "Aprobó prueba estandarizada"),
            new Columna(PLAN_NACIONAL, "Plan nacional"),
            new Columna(CENTRO, "Centro de procedencia"),
            new Columna(IMAGEN, "Autoriza uso de imagen"),
            new Columna(APOYO, "Apoyo curricular"),
            new Columna(BECADO, "Becado"),
            new Columna(ENFERMEDAD, "Enfermedad"),
            new Columna(MEDICAMENTOS, "Medicamentos"),
            new Columna(POLIZA, "Número de póliza"),
            new Columna(POLIZA_RIGE, "Póliza rige"),
            new Columna(POLIZA_VENCE, "Póliza vence"),
            new Columna(ENC1_NOMBRE, "Encargado 1 nombre"),
            new Columna(ENC1_CEDULA, "Encargado 1 cédula"),
            new Columna(ENC1_CORREO, "Encargado 1 correo"),
            new Columna(ENC1_USUARIO, "Encargado 1 usuario"),
            new Columna(ENC1_CONTRASENA, "Encargado 1 contraseña"),
            new Columna(ENC1_TELEFONO, "Encargado 1 teléfono"),
            new Columna(ENC1_TIPO, "Encargado 1 tipo de teléfono"),
            new Columna(ENC2_NOMBRE, "Encargado 2 nombre"),
            new Columna(ENC2_CEDULA, "Encargado 2 cédula"),
            new Columna(ENC2_CORREO, "Encargado 2 correo"),
            new Columna(ENC2_USUARIO, "Encargado 2 usuario"),
            new Columna(ENC2_CONTRASENA, "Encargado 2 contraseña"),
            new Columna(ENC2_TELEFONO, "Encargado 2 teléfono"),
            new Columna(ENC2_TIPO, "Encargado 2 tipo de teléfono"));

    private static final Map<String, String> CLAVE_POR_TITULO = mapaTitulos();

    private CargaEstudiantesExcel() {
    }

    public static byte[] plantilla() throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet estudiantes = libro.createSheet(HOJA);
            escribirTitulos(libro, estudiantes, false);
            aplicarListas(estudiantes);
            anchos(estudiantes);
            estudiantes.createFreezePane(0, 1);

            Sheet instrucciones = libro.createSheet("Instrucciones");
            escribirInstrucciones(libro, instrucciones);

            Sheet ejemplo = libro.createSheet("Ejemplo");
            escribirEjemplo(libro, ejemplo);

            libro.write(out);
            return out.toByteArray();
        }
    }

    public static byte[] errores(List<Fila> filas) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet hoja = libro.createSheet(HOJA);
            escribirTitulos(libro, hoja, true);
            CellStyle texto = libro.createCellStyle();
            texto.setWrapText(true);
            texto.setVerticalAlignment(VerticalAlignment.TOP);
            int fila = 1;
            for (Fila origen : filas) {
                Row row = hoja.createRow(fila++);
                int col = 0;
                for (Columna columna : COLUMNAS) {
                    Cell cell = row.createCell(col++);
                    cell.setCellValue(origen.valor(columna.clave()));
                    cell.setCellStyle(texto);
                }
                Cell error = row.createCell(col);
                error.setCellValue(origen.getError() == null ? "" : origen.getError());
                error.setCellStyle(texto);
            }
            anchos(hoja);
            hoja.setColumnWidth(COLUMNAS.size(), 80 * 256);
            hoja.createFreezePane(0, 1);
            libro.write(out);
            return out.toByteArray();
        }
    }

    public static ResultadoLectura leer(InputStream entrada) throws IOException {
        try (Workbook libro = abrir(entrada)) {
            Sheet hoja = elegirHoja(libro);
            if (hoja == null) {
                return ResultadoLectura.error(
                        "No encontré la hoja «Estudiantes». Descarga la plantilla y no cambies el nombre de esa hoja.");
            }
            Row titulos = hoja.getRow(0);
            if (titulos == null) {
                return ResultadoLectura.error(
                        "La primera fila tiene que ser la de los títulos de la plantilla, sin filas encima.");
            }
            Map<String, Integer> columnas = new LinkedHashMap<>();
            List<String> desconocidas = new ArrayList<>();
            DataFormatter formatter = new DataFormatter(Locale.ROOT);
            FormulaEvaluator evaluator = libro.getCreationHelper().createFormulaEvaluator();
            for (int i = 0; i < titulos.getLastCellNum(); i++) {
                String titulo = texto(titulos.getCell(i), formatter, evaluator);
                if (titulo.isBlank()) {
                    continue;
                }
                String normalizado = normalizarTitulo(titulo);
                if ("errores".equals(normalizado)) {
                    continue;
                }
                String clave = CLAVE_POR_TITULO.get(normalizado);
                if (clave == null) {
                    desconocidas.add(titulo);
                    continue;
                }
                if (columnas.containsKey(clave)) {
                    return ResultadoLectura.error(
                            "La columna «" + titulo + "» está repetida. Deja un solo título por dato.");
                }
                columnas.put(clave, i);
            }
            if (!desconocidas.isEmpty()) {
                return ResultadoLectura.error(
                        "Estas columnas no están en la plantilla: " + String.join(", ", desconocidas)
                                + ". Quita las columnas extra o descarga la plantilla de nuevo. "
                                + "La columna Errores sí puede venir si estás corrigiendo un archivo anterior.");
            }
            List<String> faltantes = new ArrayList<>();
            for (Columna columna : COLUMNAS) {
                if (!columnas.containsKey(columna.clave())) {
                    faltantes.add(columna.titulo());
                }
            }
            if (!faltantes.isEmpty()) {
                return ResultadoLectura.error(
                        "Faltan columnas de la plantilla: " + String.join(", ", faltantes)
                                + ". Descarga la plantilla y no borres los títulos.");
            }

            List<Fila> filas = new ArrayList<>();
            int ultima = hoja.getLastRowNum();
            for (int i = 1; i <= ultima; i++) {
                Row row = hoja.getRow(i);
                if (row == null) {
                    continue;
                }
                Map<String, String> valores = new LinkedHashMap<>();
                boolean vacia = true;
                for (Columna columna : COLUMNAS) {
                    String valor = texto(row.getCell(columnas.get(columna.clave())), formatter, evaluator);
                    valores.put(columna.clave(), valor);
                    if (!valor.isBlank()) {
                        vacia = false;
                    }
                }
                if (vacia) {
                    continue;
                }
                filas.add(new Fila(i + 1, valores));
                if (filas.size() > MAX_FILAS) {
                    return ResultadoLectura.error(
                            "El archivo tiene más de " + MAX_FILAS
                                    + " estudiantes. Divídelo en archivos de hasta " + MAX_FILAS
                                    + " filas e impórtalos por partes.");
                }
            }
            if (filas.isEmpty()) {
                return ResultadoLectura.error(
                        "El archivo no tiene estudiantes. Escribe los datos desde la fila 2, debajo de los títulos.");
            }
            return new ResultadoLectura(null, filas);
        }
    }

    private static Workbook abrir(InputStream entrada) throws IOException {
        try {
            return WorkbookFactory.create(entrada);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("No se pudo leer el archivo.", e);
        }
    }

    private static Sheet elegirHoja(Workbook libro) {
        for (int i = 0; i < libro.getNumberOfSheets(); i++) {
            if (HOJA.equalsIgnoreCase(libro.getSheetName(i).trim())) {
                return libro.getSheetAt(i);
            }
        }
        if (libro.getNumberOfSheets() == 1) {
            return libro.getSheetAt(0);
        }
        return null;
    }

    private static void escribirTitulos(XSSFWorkbook libro, Sheet hoja, boolean conErrores) {
        Row row = hoja.createRow(0);
        row.setHeightInPoints(32);
        CellStyle estilo = estiloTitulo(libro);
        int col = 0;
        for (Columna columna : COLUMNAS) {
            Cell cell = row.createCell(col++);
            cell.setCellValue(columna.titulo());
            cell.setCellStyle(estilo);
        }
        if (conErrores) {
            Cell cell = row.createCell(col);
            cell.setCellValue(COLUMNA_ERRORES);
            cell.setCellStyle(estilo);
        }
    }

    private static void escribirInstrucciones(XSSFWorkbook libro, Sheet hoja) {
        CellStyle estilo = libro.createCellStyle();
        estilo.setWrapText(true);
        estilo.setVerticalAlignment(VerticalAlignment.TOP);
        String[] lineas = {
                "Cómo llenar la hoja Estudiantes",
                "1. Una fila es un estudiante. Los títulos de la fila 1 no se modifican.",
                "2. Para que la fila se guarde hacen falta primer nombre, primer apellido, cédula y período. El período tiene que existir en la configuración académica de esta sede.",
                "3. El resto puede ir vacío. Lo que se guarda queda como matrícula en borrador. Esta carga no pide documentos.",
                "4. Puedes incluir hasta dos encargados en la misma fila. Si todos sus campos van vacíos, el estudiante se guarda sin encargado.",
                "5. Si escribes algún dato de un encargado, completan nombre, correo, usuario y contraseña. El tipo de teléfono puede ser Celular, Trabajo, Casa o Emergencia.",
                "6. Si el estudiante o un encargado ya existen, la fila no se guarda. El archivo de errores te pide verificar los datos.",
                "7. Si dos estudiantes comparten encargado, escribe al encargado solo en la primera fila. En la otra déjalo vacío y vincúlalo después en Matrícula.",
                "8. Si una fila tiene un dato incorrecto, no se guarda nada de esa fila: ni el estudiante ni sus encargados.",
                "9. Género: Hombre, Mujer u Otro. Prueba estandarizada: Sí, No o No aplica. Plan nacional, uso de imagen, apoyo curricular y becado: Sí o No.",
                "10. Nivel: un número del 1 al 12. Sección: el nombre tal como está en la sede, por ejemplo A. Si la dejas vacía, el borrador queda sin sección.",
                "11. Fechas: aaaa-mm-dd o dd/mm/aaaa. Provincia, cantón y distrito tienen que coincidir (por ejemplo San José, Escazú, San Rafael).",
                "12. Puedes corregir el archivo de errores y volver a subirlo. La columna Errores se ignora.",
                "La hoja Ejemplo no se importa. Copia su fila a Estudiantes y cambia los datos."
        };
        for (int i = 0; i < lineas.length; i++) {
            Row row = hoja.createRow(i);
            row.setHeightInPoints(i == 0 ? 22 : 32);
            Cell cell = row.createCell(0);
            cell.setCellValue(lineas[i]);
            cell.setCellStyle(estilo);
        }
        hoja.setColumnWidth(0, 140 * 256);
    }

    private static void escribirEjemplo(XSSFWorkbook libro, Sheet ejemplo) {
        Row nota = ejemplo.createRow(0);
        nota.setHeightInPoints(32);
        Cell aviso = nota.createCell(0);
        aviso.setCellValue("Esta hoja es solo un ejemplo. No se importa. Copia la fila de datos a la hoja Estudiantes y cambia los datos.");
        ejemplo.addMergedRegion(new CellRangeAddress(0, 0, 0, 6));
        Row titulos = ejemplo.createRow(1);
        CellStyle estilo = estiloTitulo(libro);
        int col = 0;
        for (Columna columna : COLUMNAS) {
            Cell cell = titulos.createCell(col++);
            cell.setCellValue(columna.titulo());
            cell.setCellStyle(estilo);
        }
        Map<String, String> muestra = new LinkedHashMap<>();
        muestra.put(PRIMER_NOMBRE, "Camila");
        muestra.put(SEGUNDO_NOMBRE, "Elena");
        muestra.put(PRIMER_APELLIDO, "Herrera");
        muestra.put(SEGUNDO_APELLIDO, "Solís");
        muestra.put(CEDULA, "1-2345-6789");
        muestra.put(PERIODO, "2026");
        muestra.put(FECHA_NACIMIENTO, "2014-03-12");
        muestra.put(GENERO, "Mujer");
        muestra.put(NACIONALIDAD, "Costa Rica");
        muestra.put(CELULAR, "8888-0000");
        muestra.put(CORREO, "camila.herrera@ejemplo.com");
        muestra.put(USUARIO, "camila.herrera");
        muestra.put(CONTRASENA, "clave-temporal");
        muestra.put(PROVINCIA, "San José");
        muestra.put(CANTON, "Escazú");
        muestra.put(DISTRITO, "San Rafael");
        muestra.put(DIRECCION, "200 metros norte de la iglesia");
        muestra.put(NIVEL, "7");
        muestra.put(SECCION, "A");
        muestra.put(PRUEBA, "Sí");
        muestra.put(PLAN_NACIONAL, "Sí");
        muestra.put(CENTRO, "Escuela Central");
        muestra.put(IMAGEN, "Sí");
        muestra.put(APOYO, "No");
        muestra.put(BECADO, "No");
        muestra.put(ENC1_NOMBRE, "Laura Soto Monge");
        muestra.put(ENC1_CEDULA, "2-3456-7890");
        muestra.put(ENC1_CORREO, "laura.soto@ejemplo.com");
        muestra.put(ENC1_USUARIO, "laura.soto");
        muestra.put(ENC1_CONTRASENA, "clave-temporal");
        muestra.put(ENC1_TELEFONO, "8888-1111");
        muestra.put(ENC1_TIPO, "Celular");
        Row datos = ejemplo.createRow(2);
        col = 0;
        for (Columna columna : COLUMNAS) {
            datos.createCell(col++).setCellValue(muestra.getOrDefault(columna.clave(), ""));
        }
        anchos(ejemplo);
    }

    private static void aplicarListas(Sheet hoja) {
        lista(hoja, GENERO, new String[] { "Hombre", "Mujer", "Otro" });
        lista(hoja, PRUEBA, new String[] { "Sí", "No", "No aplica" });
        String[] siNo = { "Sí", "No" };
        lista(hoja, PLAN_NACIONAL, siNo);
        lista(hoja, IMAGEN, siNo);
        lista(hoja, APOYO, siNo);
        lista(hoja, BECADO, siNo);
        lista(hoja, PROVINCIA, new String[] {
                "San José", "Alajuela", "Cartago", "Heredia", "Guanacaste", "Puntarenas", "Limón" });
        String[] tipos = { "Celular", "Trabajo", "Casa", "Emergencia" };
        lista(hoja, ENC1_TIPO, tipos);
        lista(hoja, ENC2_TIPO, tipos);
        String[] niveles = new String[12];
        for (int i = 0; i < 12; i++) {
            niveles[i] = String.valueOf(i + 1);
        }
        lista(hoja, NIVEL, niveles);
    }

    private static void lista(Sheet hoja, String clave, String[] valores) {
        int columna = indice(clave);
        DataValidationHelper helper = hoja.getDataValidationHelper();
        DataValidationConstraint constraint = helper.createExplicitListConstraint(valores);
        CellRangeAddressList rango = new CellRangeAddressList(1, MAX_FILAS, columna, columna);
        DataValidation validacion = helper.createValidation(constraint, rango);
        validacion.setShowErrorBox(false);
        validacion.setSuppressDropDownArrow(true);
        hoja.addValidationData(validacion);
    }

    private static int indice(String clave) {
        for (int i = 0; i < COLUMNAS.size(); i++) {
            if (COLUMNAS.get(i).clave().equals(clave)) {
                return i;
            }
        }
        throw new IllegalStateException("Columna desconocida: " + clave);
    }

    private static void anchos(Sheet hoja) {
        for (int i = 0; i < COLUMNAS.size(); i++) {
            int ancho = switch (COLUMNAS.get(i).clave()) {
                case DIRECCION, CENTRO, ENFERMEDAD, MEDICAMENTOS, ENC1_NOMBRE, ENC2_NOMBRE -> 36;
                case CORREO, ENC1_CORREO, ENC2_CORREO, PRUEBA -> 32;
                default -> 20;
            };
            hoja.setColumnWidth(i, ancho * 256);
        }
    }

    private static CellStyle estiloTitulo(XSSFWorkbook libro) {
        XSSFCellStyle estilo = libro.createCellStyle();
        Font fuente = libro.createFont();
        fuente.setBold(true);
        fuente.setColor(IndexedColors.WHITE.getIndex());
        estilo.setFont(fuente);
        estilo.setFillForegroundColor(new XSSFColor(new byte[] { (byte) 45, (byte) 90, (byte) 135 }, null));
        estilo.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        estilo.setAlignment(HorizontalAlignment.LEFT);
        estilo.setVerticalAlignment(VerticalAlignment.CENTER);
        estilo.setWrapText(true);
        estilo.setBorderBottom(BorderStyle.THIN);
        return estilo;
    }

    private static String texto(Cell cell, DataFormatter formatter, FormulaEvaluator evaluator) {
        if (cell == null) {
            return "";
        }
        try {
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toLocalDate().toString();
            }
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                double numero = cell.getNumericCellValue();
                if (!Double.isFinite(numero)) {
                    return "";
                }
                if (numero == Math.rint(numero) && Math.abs(numero) < 1e15d) {
                    return Long.toString((long) numero);
                }
                return BigDecimal.valueOf(numero).stripTrailingZeros().toPlainString();
            }
        } catch (Exception ignored) {
            // Si la celda no se puede leer como fecha o número, se usa el texto visible.
        }
        String valor = formatter.formatCellValue(cell, evaluator);
        return valor == null ? "" : valor.trim();
    }

    public static String normalizarTitulo(String texto) {
        if (texto == null) {
            return "";
        }
        String n = Normalizer.normalize(texto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replace("*", "")
                .replaceAll("\\s+", " ")
                .trim();
        return n;
    }

    private static Map<String, String> mapaTitulos() {
        Map<String, String> mapa = new LinkedHashMap<>();
        for (Columna columna : COLUMNAS) {
            mapa.put(normalizarTitulo(columna.titulo()), columna.clave());
        }
        return mapa;
    }

    public record Columna(String clave, String titulo) {
    }

    public static final class Fila {
        private final int numero;
        private final Map<String, String> valores;
        private String error;

        Fila(int numero, Map<String, String> valores) {
            this.numero = numero;
            this.valores = valores;
        }

        public int getNumero() {
            return numero;
        }

        public String valor(String clave) {
            String valor = valores.get(clave);
            return valor == null ? "" : valor;
        }

        public String getError() {
            return error;
        }

        public void setError(String error) {
            this.error = error;
        }
    }

    public record ResultadoLectura(String errorFormato, List<Fila> filas) {
        static ResultadoLectura error(String mensaje) {
            return new ResultadoLectura(mensaje, List.of());
        }
    }
}
