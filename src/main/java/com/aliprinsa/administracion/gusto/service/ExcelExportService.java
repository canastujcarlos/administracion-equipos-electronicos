package main.java.com.aliprinsa.administracion.gusto.service;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import main.java.com.aliprinsa.administracion.gusto.model.DatosComputo;
import main.java.com.aliprinsa.administracion.gusto.model.Equipo;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

/**
 * Exporta el inventario con el mismo formato de la plantilla de la empresa
 * (Inventario_Equipos_Sistemas_Practicantes.xlsx): hoja "Inventario" con las
 * 27 columnas A..AA en el mismo orden, y hoja "Resumen" con formulas.
 * Las columnas de computo solo se llenan en equipos tipo PC (ver TiposEquipo).
 */
public class ExcelExportService {

    /** Mismas 27 columnas y encabezados de la plantilla original (A..AA). */
    private static final String[] COLUMNAS = {
        "Código activo", "Fecha levantamiento", "Sede / Área", "Ubicación", "Responsable",
        "Departamento", "Tipo de equipo", "Marca", "Modelo", "No. de serie / Service Tag",
        "Nombre de equipo (hostname)", "Procesador (CPU)", "RAM (GB)", "Tipo de disco",
        "Capacidad disco (GB)", "Sistema operativo", "Versión / Edición",
        "Dominio / Grupo de trabajo", "Dirección IP", "MAC Ethernet", "Antivirus / Protección",
        "Estado físico", "Estado funcional", "Requiere atención", "Accesorios",
        "Observaciones", "Levantado por"
    };

    private static final int COL_FECHA = 1;
    private static final int COL_RAM = 12;
    private static final int COL_DISCO_GB = 14;
    private static final int COL_ESTADO_FUNCIONAL = 22;   // columna W

    // Misma distribucion que la plantilla: encabezado en la fila 5, datos desde la fila 6
    private static final int FILA_TITULO = 0;
    private static final int FILA_SUBTITULO = 2;
    private static final int FILA_HEADER = 4;
    private static final int PRIMERA_FILA_EXCEL = 6;
    private static final int ULTIMA_FILA_PLANTILLA = 155;

    public void exportarEquipos(List<Equipo> equipos, File destino) throws IOException {
        Path meta = destino.toPath().toAbsolutePath();
        // Se escribe en un temporal; el archivo real solo se toca cuando todo salio bien
        Path temporal = Files.createTempFile(meta.getParent(), "export-", ".tmp");
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            int ultimaFilaExcel = Math.max(ULTIMA_FILA_PLANTILLA, PRIMERA_FILA_EXCEL - 1 + equipos.size());

            crearHojaInventario(wb, equipos);
            crearHojaResumen(wb, ultimaFilaExcel);
            wb.setForceFormulaRecalculation(true);

            try (OutputStream out = Files.newOutputStream(temporal)) {
                wb.write(out);
            }
            try {
                Files.move(temporal, meta, StandardCopyOption.REPLACE_EXISTING);
            } catch (FileSystemException e) {
                throw new ReglaNegocioException(
                        "No se pudo guardar el archivo. Si está abierto en Excel, ciérralo e inténtalo de nuevo.");
            }
        } finally {
            Files.deleteIfExists(temporal);
        }
    }

    // ---------- Hoja Inventario ----------

    private void crearHojaInventario(XSSFWorkbook wb, List<Equipo> equipos) {
        Sheet hoja = wb.createSheet("Inventario");
        int ultimaCol = COLUMNAS.length - 1;

        // Estilos
        XSSFCellStyle estTitulo = estilo(wb, null, "1E3A5F", true, 16);
        XSSFCellStyle estSub = estilo(wb, null, "5B7A9D", false, 11);
        XSSFCellStyle estHeader = estilo(wb, "F97316", "FFFFFF", true, 11);
        estHeader.setAlignment(HorizontalAlignment.LEFT);
        estHeader.setWrapText(true);

        String[] fondos = { "F2F7FD", "E3EEFA" };      // fila par / impar
        short fmtFecha = wb.createDataFormat().getFormat("yyyy-mm-dd");
        XSSFCellStyle[] txt = new XSSFCellStyle[2];
        XSSFCellStyle[] fec = new XSSFCellStyle[2];
        XSSFCellStyle[] num = new XSSFCellStyle[2];
        for (int k = 0; k < 2; k++) {
            txt[k] = estilo(wb, fondos[k], "1E3A5F", false, 11);
            fec[k] = estilo(wb, fondos[k], "1E3A5F", false, 11);
            fec[k].setDataFormat(fmtFecha);
            fec[k].setAlignment(HorizontalAlignment.LEFT);
            num[k] = estilo(wb, fondos[k], "1E3A5F", false, 11);
            num[k].setAlignment(HorizontalAlignment.LEFT);
        }
        XSSFCellStyle estOk = estilo(wb, "C7F0D8", "14532D", true, 11);     // verde
        XSSFCellStyle estRep = estilo(wb, "FDE9A8", "854D0E", true, 11);    // ambar
        XSSFCellStyle estBaja = estilo(wb, "FBCFD8", "9F1239", true, 11);   // rosa
        XSSFCellStyle estRev = estilo(wb, "CFE3FA", "1E3A5F", true, 11);    // azul pastel

        // Titulo y subtitulo (combinados para no ensanchar la columna A)
        Row t = hoja.createRow(FILA_TITULO);
        t.setHeightInPoints(26);
        Cell ct = t.createCell(0);
        ct.setCellValue("INVENTARIO DE EQUIPOS INFORMÁTICOS | SISTEMAS");
        ct.setCellStyle(estTitulo);
        hoja.addMergedRegion(new CellRangeAddress(FILA_TITULO, FILA_TITULO, 0, ultimaCol));

        Row s = hoja.createRow(FILA_SUBTITULO);
        Cell cs = s.createCell(0);
        cs.setCellValue("Generado el " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                + " · " + equipos.size() + " equipo(s)");
        cs.setCellStyle(estSub);
        hoja.addMergedRegion(new CellRangeAddress(FILA_SUBTITULO, FILA_SUBTITULO, 0, ultimaCol));

        // Encabezado
        Row h = hoja.createRow(FILA_HEADER);
        h.setHeightInPoints(32);
        for (int i = 0; i < COLUMNAS.length; i++) {
            Cell c = h.createCell(i);
            c.setCellValue(COLUMNAS[i]);
            c.setCellStyle(estHeader);
        }

        // Datos
        int fila = FILA_HEADER + 1;
        for (int n = 0; n < equipos.size(); n++) {
            Equipo e = equipos.get(n);
            int k = n % 2;
            Row r = hoja.createRow(fila++);
            r.setHeightInPoints(20);

            // Solo las PC llevan datos de computo; el resto deja esas columnas vacias
            DatosComputo c = TiposEquipo.requiereComputo(e.tipo()) ? e.computo() : null;

            texto(r, 0, e.codigoInventario(), txt[k]);
            fecha(r, COL_FECHA, e.fechaLevantamiento(), fec[k]);
            texto(r, 2, e.sede(), txt[k]);
            texto(r, 3, e.ubicacion(), txt[k]);
            texto(r, 4, e.responsable(), txt[k]);
            texto(r, 5, e.departamento(), txt[k]);
            texto(r, 6, e.tipo(), txt[k]);
            texto(r, 7, e.marca(), txt[k]);
            texto(r, 8, e.modelo(), txt[k]);
            texto(r, 9, e.numeroSerie(), txt[k]);
            texto(r, 10, e.hostname(), txt[k]);

            // ----- Datos de computo (11..17) -----
            texto(r, 11, c == null ? null : c.procesador(), txt[k]);
            numero(r, COL_RAM, c == null ? null : c.ramGb(), num[k]);
            texto(r, 13, c == null ? null : c.tipoDisco(), txt[k]);
            numero(r, COL_DISCO_GB, c == null ? null : c.capacidadDiscoGb(), num[k]);
            texto(r, 15, c == null ? null : c.so(), txt[k]);
            texto(r, 16, c == null ? null : c.versionSo(), txt[k]);
            texto(r, 17, c == null ? null : c.dominioGrupo(), txt[k]);

            texto(r, 18, e.ipAddress(), txt[k]);
            texto(r, 19, e.macAddress(), txt[k]);
            texto(r, 20, c == null ? null : c.antivirus(), txt[k]);
            texto(r, 21, e.estadoFisico(), txt[k]);

            String estado = e.estadoFuncional();
            CellStyle estEstado = switch (EstadosFuncionales.categoria(estado)) {
                case OK -> estOk;
                case FALLA -> estRep;
                case BAJA -> estBaja;
                case REVISION -> estRev;
                default -> txt[k];
            };
            texto(r, COL_ESTADO_FUNCIONAL, estado, estEstado);

            texto(r, 23, e.requiereAtencion() ? "Sí" : "No", txt[k]);
            texto(r, 24, e.accesorios(), txt[k]);
            texto(r, 25, e.observaciones(), txt[k]);
            texto(r, 26, e.levantadoPor(), txt[k]);
        }

        // Detalles finales
        hoja.createFreezePane(1, FILA_HEADER + 1);
        if (!equipos.isEmpty()) {
            hoja.setAutoFilter(new CellRangeAddress(FILA_HEADER, fila - 1, 0, ultimaCol));
        }
        for (int i = 0; i < COLUMNAS.length; i++) {
            hoja.autoSizeColumn(i);
            hoja.setColumnWidth(i, Math.min(hoja.getColumnWidth(i) + 1200, 50 * 256));
        }
        hoja.setDisplayGridlines(false);
    }

    // ---------- Hoja Resumen (mismas formulas de la plantilla) ----------

    private void crearHojaResumen(XSSFWorkbook wb, int ultimaFila) {
        Sheet hoja = wb.createSheet("Resumen");

        XSSFCellStyle estTitulo = estilo(wb, null, "1E3A5F", true, 16);
        XSSFCellStyle estHeader = estilo(wb, "F97316", "FFFFFF", true, 11);
        estHeader.setAlignment(HorizontalAlignment.LEFT);
        XSSFCellStyle estTxt = estilo(wb, "F2F7FD", "1E3A5F", false, 11);
        XSSFCellStyle estNum = estilo(wb, "E3EEFA", "1E3A5F", true, 11);
        estNum.setAlignment(HorizontalAlignment.LEFT);

        Row t = hoja.createRow(0);
        t.setHeightInPoints(26);
        Cell ct = t.createCell(0);
        ct.setCellValue("RESUMEN DEL INVENTARIO");
        ct.setCellStyle(estTitulo);
        hoja.addMergedRegion(new CellRangeAddress(0, 0, 0, 1));

        Row h = hoja.createRow(3);
        h.setHeightInPoints(24);
        Cell h0 = h.createCell(0); h0.setCellValue("Indicador"); h0.setCellStyle(estHeader);
        Cell h1 = h.createCell(1); h1.setCellValue("Cantidad"); h1.setCellStyle(estHeader);

        String codigos = "Inventario!A" + PRIMERA_FILA_EXCEL + ":A" + ultimaFila;
        String estados = "Inventario!W" + PRIMERA_FILA_EXCEL + ":W" + ultimaFila;
        String atencion = "Inventario!X" + PRIMERA_FILA_EXCEL + ":X" + ultimaFila;

        String[][] filas = {
            { "Equipos registrados", "COUNTA(" + codigos + ")" },
            { "Operativos", "COUNTIF(" + estados + ",\"Operativo\")" },
            { "Con fallas", "COUNTIF(" + estados + ",\"Con fallas\")" },
            { "Fuera de servicio", "COUNTIF(" + estados + ",\"Fuera de servicio\")" },
            { "Pendientes de revisión", "COUNTIF(" + estados + ",\"Pendiente*\")" },
            { "Requieren atención", "COUNTIF(" + atencion + ",\"Sí\")" }
        };
        for (int i = 0; i < filas.length; i++) {
            Row r = hoja.createRow(4 + i);
            r.setHeightInPoints(20);
            texto(r, 0, filas[i][0], estTxt);
            Cell c = r.createCell(1);
            c.setCellFormula(filas[i][1]);
            c.setCellStyle(estNum);
        }

        hoja.setColumnWidth(0, 30 * 256);
        hoja.setColumnWidth(1, 14 * 256);
        hoja.setDisplayGridlines(false);
    }

    // ---------- Auxiliares ----------

    /** Texto; si es null deja la celda vacia (conserva el color de la fila). */
    private void texto(Row r, int col, String valor, CellStyle estilo) {
        Cell c = r.createCell(col);
        if (valor != null && !valor.isBlank()) c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    private void numero(Row r, int col, Integer valor, CellStyle estilo) {
        Cell c = r.createCell(col);
        if (valor != null) c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    private void fecha(Row r, int col, LocalDate valor, CellStyle estilo) {
        Cell c = r.createCell(col);
        if (valor != null) c.setCellValue(valor);
        c.setCellStyle(estilo);
    }

    /** fondo = hex sin # (o null para sin fondo); texto = hex sin #. */
    private XSSFCellStyle estilo(XSSFWorkbook wb, String fondo, String texto, boolean negrita, int tam) {
        XSSFCellStyle st = wb.createCellStyle();
        XSSFFont f = wb.createFont();
        f.setFontName("Segoe UI");
        f.setFontHeightInPoints((short) tam);
        f.setBold(negrita);
        f.setColor(color(texto));
        st.setFont(f);
        st.setVerticalAlignment(VerticalAlignment.CENTER);

        if (fondo != null) {
            st.setFillForegroundColor(color(fondo));
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return st;
    }

    private XSSFColor color(String hex) {
        int rgb = Integer.parseInt(hex, 16);
        byte[] bytes = { (byte) ((rgb >> 16) & 0xFF), (byte) ((rgb >> 8) & 0xFF), (byte) (rgb & 0xFF) };
        return new XSSFColor(bytes, new DefaultIndexedColorMap());
    }
}