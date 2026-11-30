package main.java.com.aliprinsa.administracion.gusto.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import main.java.com.aliprinsa.administracion.gusto.model.ImportacionTelefonos;
import main.java.com.aliprinsa.administracion.gusto.model.ImportacionTelefonos.Fila;
import main.java.com.aliprinsa.administracion.gusto.model.ImportacionTelefonos.Resultado;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Importa teléfonos desde un .xlsx. Solo lee las columnas telefono, sim, Responsable y Proyecto.
 * Valida TODO el archivo antes de tocar la BD: si hay errores no se guarda nada.
 */
public class ImportacionTelefonosService {

    private static final long MAX_BYTES = 10L * 1024 * 1024;
    private static final int MAX_FILAS = 5000;
    private static final int MAX_ERRORES = 200;
    private static final int FILAS_PARA_ENCABEZADO = 10;
    private static final int MAX_PROYECTO = 100;

    private final TelefonoRepository repository;

    public ImportacionTelefonosService(TelefonoRepository repository) {
        this.repository = repository;
    }

    public Resultado importar(File archivo) throws Exception {
        Permisos.exigirAdmin();
        if (archivo == null || !archivo.isFile()) throw new ReglaNegocioException("Selecciona el archivo de Excel.");
        if (!archivo.getName().toLowerCase(Locale.ROOT).endsWith(".xlsx"))
            throw new ReglaNegocioException("El archivo debe ser .xlsx (en Excel: Guardar como → Libro de Excel).");
        if (archivo.length() > MAX_BYTES) throw new ReglaNegocioException("El archivo pesa más de 10 MB.");

        List<Fila> filas = new ArrayList<>();
        List<String> errores = new ArrayList<>();
        leer(archivo, filas, errores);

        if (!errores.isEmpty()) return new Resultado(0, 0, null, errores);
        if (filas.isEmpty()) throw new ReglaNegocioException("No se encontraron filas con datos debajo de los encabezados.");
        return repository.importar(filas, archivo.getName());
    }

    private void leer(File archivo, List<Fila> filas, List<String> errores) throws IOException {
        try (InputStream in = Files.newInputStream(archivo.toPath());
             XSSFWorkbook wb = new XSSFWorkbook(in)) {

            Sheet hoja = wb.getSheetAt(0);
            DataFormatter fmt = new DataFormatter();
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();

            // ---- encabezados ----
            int filaEnc = -1, cTel = -1, cSim = -1, cResp = -1, cProy = -1;
            int tope = Math.min(hoja.getLastRowNum(), FILAS_PARA_ENCABEZADO - 1);
            for (int r = Math.max(0, hoja.getFirstRowNum()); r <= tope && filaEnc < 0; r++) {
                Row row = hoja.getRow(r);
                if (row == null) continue;
                int t = -1, s = -1, re = -1, p = -1;
                for (Cell c : row) {
                    int i = c.getColumnIndex();
                    switch (ImportacionTelefonos.normalizar(leerCelda(c, fmt, ev))) {
                        case "telefono", "numero" -> { if (t < 0) t = i; }
                        case "sim" -> { if (s < 0) s = i; }
                        case "responsable" -> { if (re < 0) re = i; }
                        case "proyecto" -> { if (p < 0) p = i; }
                        default -> { }
                    }
                }
                if (t >= 0) { filaEnc = r; cTel = t; cSim = s; cResp = re; cProy = p; }
            }
            if (filaEnc < 0)
                throw new ReglaNegocioException("No se encontró la columna «telefono» en las primeras "
                        + FILAS_PARA_ENCABEZADO + " filas de la primera hoja.");
            if (hoja.getLastRowNum() - filaEnc > MAX_FILAS)
                throw new ReglaNegocioException("El archivo tiene más de " + MAX_FILAS + " filas. Divídelo en partes.");

            // ---- filas ----
            Map<String, Integer> numerosVistos = new HashMap<>();
            Map<String, Integer> simsVistas = new HashMap<>();
            for (int r = filaEnc + 1; r <= hoja.getLastRowNum(); r++) {
                Row row = hoja.getRow(r);
                if (row == null) continue;
                String numero = celda(row, cTel, fmt, ev);
                String sim = celda(row, cSim, fmt, ev);
                String resp = celda(row, cResp, fmt, ev);
                String proy = celda(row, cProy, fmt, ev);
                if (numero == null && sim == null && resp == null && proy == null) continue;   // fila vacía

                int n = r + 1;   // número de fila como lo ve el usuario en Excel
                try {
                    if (numero == null) throw new ReglaNegocioException("falta el teléfono.");
                    numero = TelefonoService.validarNumero(numero.replaceAll("[\\s().-]", ""));
                    if (numero == null) throw new ReglaNegocioException("falta el teléfono.");
                    sim = TelefonoService.validarSim(sim);
                    resp = TelefonoService.validarResponsable(resp);
                    if (proy != null) {
                        proy = proy.replaceAll("\\s+", " ").trim();
                        if (proy.length() > MAX_PROYECTO)
                            throw new ReglaNegocioException("el proyecto no puede pasar de " + MAX_PROYECTO + " caracteres.");
                    }
                    Integer previa = numerosVistos.putIfAbsent(ImportacionTelefonos.clave(numero), n);
                    if (previa != null) throw new ReglaNegocioException("el teléfono ya aparece en la fila " + previa + ".");
                    if (sim != null) {
                        previa = simsVistas.putIfAbsent(sim, n);
                        if (previa != null) throw new ReglaNegocioException("la SIM ya aparece en la fila " + previa + ".");
                    }
                    filas.add(new Fila(n, numero, sim, resp, proy));
                } catch (ReglaNegocioException e) {
                    errores.add("Fila " + n + ": " + e.getMessage());
                    if (errores.size() >= MAX_ERRORES) {
                        errores.add("… se detuvo la revisión por demasiados errores.");
                        return;
                    }
                }
            }
        } catch (ReglaNegocioException e) {
            throw e;
        } catch (FileSystemException e) {
            throw new ReglaNegocioException("No se pudo abrir el archivo. Si está abierto en Excel, ciérralo e inténtalo de nuevo.");
        } catch (IOException | RuntimeException e) {
            throw new ReglaNegocioException("No se pudo leer el archivo. Verifica que sea un .xlsx válido y no esté dañado.");
        }
    }

    private static String celda(Row row, int col, DataFormatter fmt, FormulaEvaluator ev) {
        return col < 0 ? null : leerCelda(row.getCell(col), fmt, ev);
    }

    /** Devuelve el texto de la celda (null si está vacía). Los números enteros largos no salen en notación científica. */
    private static String leerCelda(Cell c, DataFormatter fmt, FormulaEvaluator ev) {
        if (c == null) return null;
        CellType tipo = c.getCellType();
        if (tipo == CellType.FORMULA) tipo = ev.evaluateFormulaCell(c);
        String s;
        if (tipo == CellType.NUMERIC && !DateUtil.isCellDateFormatted(c)) {
            double v = c.getNumericCellValue();
            s = (v == Math.rint(v)) ? new BigDecimal(v).toPlainString() : fmt.formatCellValue(c, ev);
        } else {
            s = fmt.formatCellValue(c, ev);
        }
        s = s == null ? "" : s.replace('\u00A0', ' ').trim();
        return s.isEmpty() ? null : s;
    }
    
    
    public ImportacionTelefonos.ResultadoReversion revertir(int loteId, boolean forzar) throws Exception {
      Permisos.exigirAdmin();
      if (loteId <= 0) throw new ReglaNegocioException("Selecciona el lote de importación.");
        return repository.revertir(loteId, forzar);
    }
        
    public List<ImportacionTelefonos.LoteImportacion> listarLotes() throws Exception {
        Permisos.exigirAdmin();
        return repository.listarLotesImportacion();
    }
}