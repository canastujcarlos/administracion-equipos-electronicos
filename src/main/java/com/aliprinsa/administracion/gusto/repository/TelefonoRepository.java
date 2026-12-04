package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.ImportacionTelefonos;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Acceso a datos de Teléfonos. Solo toca telefonos, proyectos y asignaciones_telefono (y LEE marcas/empleados),
 * por lo que no puede afectar a Equipos ni a Asignaciones de equipos.
 */
public class TelefonoRepository {

        private static final String SELECT_BASE =
          "SELECT t.id, t.imei, t.marca_id, m.nombre AS marca, t.numero, t.capacidad_gb, "
        + "       t.sim, t.proyecto_id, p.nombre AS proyecto, t.responsable, "
        + "       asg.id AS asignacion_id, asg.empleado_id, "
        + "       COALESCE(CONCAT(emp.nombres, ' ', emp.apellidos), asg.responsable_libre) AS empleado, asg.fecha_inicio "
        + "FROM telefonos t "
        + "LEFT JOIN marcas m ON m.id = t.marca_id "
        + "LEFT JOIN proyectos p ON p.id = t.proyecto_id "
        + "LEFT JOIN asignaciones_telefono asg ON asg.telefono_id = t.id AND asg.fecha_fin IS NULL "
        + "LEFT JOIN empleados emp ON emp.id = asg.empleado_id "
        + "WHERE t.eliminado = 0 ";

            /** Responsable en texto que es una persona real (no vacío y no "S/ASIGNAR..."). Mantener igual en DashboardRepository. */
        private static final String RESPONSABLE_REAL =
          "(t.responsable IS NOT NULL AND TRIM(t.responsable) <> '' "
        + "AND REPLACE(t.responsable, ' ', '') NOT LIKE 'S/ASIGNAR%' "
        + "AND REPLACE(t.responsable, ' ', '') NOT LIKE 'SINASIGNAR%')";
        
        
    /** asignado: true = con responsable (empleado o texto), false = disponibles, null = todos. */
    public List<Telefono> listar(String texto, Boolean asignado) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_BASE);
        List<Object> params = new ArrayList<>();
        if (texto != null && !texto.isBlank()) {
           sql.append("AND (t.imei LIKE ? OR t.numero LIKE ? OR t.sim LIKE ? OR m.nombre LIKE ? "
         + "OR p.nombre LIKE ? OR t.responsable LIKE ? "
         + "OR COALESCE(CONCAT(emp.nombres, ' ', emp.apellidos), asg.responsable_libre) "
         + "COLLATE utf8mb4_0900_ai_ci LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 7; i++) params.add(like);
        }
           if (asignado != null) {
            sql.append(asignado ? "AND (asg.id IS NOT NULL OR " + RESPONSABLE_REAL + ") "
                                : "AND asg.id IS NULL AND NOT " + RESPONSABLE_REAL + " ");
        
        }
        sql.append("ORDER BY t.numero, t.id");
        final String consulta = sql.toString();

        return DataBaseConnection.ejecutar(cn -> {
            List<Telefono> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(consulta)) {
                for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(mapear(rs));
                }
            }
            return lista;
        });
    }

    // ---------- catálogos ----------

    public List<Catalogo> marcas() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement("SELECT id, nombre FROM marcas ORDER BY nombre");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new Catalogo(rs.getInt(1), rs.getString(2)));
            }
            return lista;
        });
    }

    public List<Catalogo> proyectos() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement("SELECT id, nombre FROM proyectos ORDER BY nombre");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new Catalogo(rs.getInt(1), rs.getString(2)));
            }
            return lista;
        });
    }
    
    
    /** Cuántos teléfonos (no eliminados) tienen asignado este proyecto, para avisar antes de borrarlo. */
    public int contarTelefonosPorProyecto(int proyectoId) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT COUNT(*) FROM telefonos WHERE proyecto_id = ? AND eliminado = 0")) {
                ps.setInt(1, proyectoId);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    /** Elimina el proyecto del catálogo. Los teléfonos que lo tenían quedan con proyecto_id = NULL (FK ON DELETE SET NULL). */
    public void eliminarProyecto(int proyectoId) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM proyectos WHERE id = ?")) {
                ps.setInt(1, proyectoId);
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException("El proyecto ya no existe (pudo eliminarlo otro usuario).");
            }
        });
    }

    /** Devuelve el id de la marca; si no existe (sin distinguir mayúsculas) la crea. */
    public int obtenerOCrearMarca(String nombre) throws SQLException {
        final int[] id = {0};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("SELECT id FROM marcas WHERE nombre = ? FOR UPDATE")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { id[0] = rs.getInt(1); return; }
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO marcas (nombre) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, nombre);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id de la marca creada.");
                    id[0] = keys.getInt(1);
                }
            }
        });
        return id[0];
    }

    /** Devuelve el id del proyecto; si no existe (sin distinguir mayúsculas ni tildes) lo crea. */
    public int obtenerOCrearProyecto(String nombre) throws SQLException {
        final int[] id = {0};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("SELECT id FROM proyectos WHERE nombre = ? FOR UPDATE")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { id[0] = rs.getInt(1); return; }
                }
            }
            id[0] = insertarProyecto(cn, nombre);
        });
        return id[0];
    }

    public List<Catalogo> empleadosActivos() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT id, CONCAT(nombres, ' ', apellidos) FROM empleados WHERE activo = TRUE ORDER BY nombres, apellidos");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new Catalogo(rs.getInt(1), rs.getString(2)));
            }
            return lista;
        });
    }

    // ---------- altas, cambios y bajas ----------

    public void insertar(String imei, Integer marcaId, String numero, Integer capacidadGb,
                         String sim, Integer proyectoId, String responsable) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                if (marcaId != null) exigirMarca(cn, marcaId);
                if (proyectoId != null) exigirProyecto(cn, proyectoId);
                int estadoId = estadoInicial(cn);

                String texto = normalizarTexto(responsable);
                boolean personaReal = texto != null && !ImportacionTelefonos.esSinAsignar(texto);

                int telefonoId;
                try (PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO telefonos (imei, marca_id, numero, capacidad_gb, sim, proyecto_id, responsable, estado_funcional_id) "
                      + "VALUES (?,?,?,?,?,?,?,?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, imei);                          // null permitido
                    ps.setObject(2, marcaId, Types.INTEGER);
                    ps.setString(3, numero);
                    ps.setObject(4, capacidadGb, Types.INTEGER);
                    ps.setString(5, sim);
                    ps.setObject(6, proyectoId, Types.INTEGER);
                    // persona real -> va como asignación; "S/ASIGNAR..." o vacío -> se guarda tal cual
                    ps.setString(7, personaReal ? null : texto);
                    ps.setInt(8, estadoId);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("No se obtuvo el id del teléfono creado.");
                        telefonoId = keys.getInt(1);
                    }
                }
                if (personaReal) crearAsignacionLibre(cn, telefonoId, texto);
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

    // estado con el que nace un teléfono nuevo
    private static int estadoInicial(Connection cn) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT id FROM estados_funcionales WHERE codigo = 'OPERATIVO'");
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) throw new ReglaNegocioException(
                    "No existe el estado «Operativo» en el catálogo. Contacta a Sistemas.");
            return rs.getInt(1);
        }
    }

     /** 'original' es lo que el usuario veía; si otro usuario lo cambió mientras tanto, no se guarda. */
    public void editar(Telefono original, String imei, Integer marcaId, String numero, Integer capacidadGb,
                       String sim, Integer proyectoId, String responsable) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                bloquearVigente(cn, original);
                if (marcaId != null) exigirMarca(cn, marcaId);
                if (proyectoId != null) exigirProyecto(cn, proyectoId);

                // El formulario manda "" si el campo está vacío y la BD guarda NULL: se comparan normalizados
                String nuevo = normalizarTexto(responsable);
                boolean cambio = !Objects.equals(nuevo, normalizarTexto(original.responsable()));
                String textoGuardado = original.responsable();      // sin cambios: se queda como estaba

                if (cambio) {
                    if (nuevo == null) {
                        textoGuardado = null;                        // lo borró en el formulario
                    } else {
                        String vigente = nombreAsignadoVigente(cn, original.id());
                        if (ImportacionTelefonos.esSinAsignar(nuevo)) {
                            if (vigente != null)
                                throw new ReglaNegocioException("Este teléfono tiene una asignación vigente. "
                                        + "Usa «Finalizar asignación» para dejarlo S/ASIGNAR.");
                            textoGuardado = nuevo;                   // "S/ASIGNAR", "S/ASIGNAR / EX FRITO"...
                        } else {
                            if (vigente != null && !vigente.equalsIgnoreCase(nuevo))
                                throw new ReglaNegocioException("Este teléfono ya tiene una asignación vigente. "
                                        + "Para cambiar de responsable usa «Finalizar asignación» y luego «Asignar».");
                            if (vigente == null) crearAsignacionLibre(cn, original.id(), nuevo);
                            textoGuardado = null;                    // ya quedó como asignación
                        }
                    }
                }

                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE telefonos SET imei = ?, marca_id = ?, numero = ?, capacidad_gb = ?, "
                      + "sim = ?, proyecto_id = ?, responsable = ? WHERE id = ?")) {
                    ps.setString(1, imei);
                    ps.setObject(2, marcaId, Types.INTEGER);
                    ps.setString(3, numero);
                    ps.setObject(4, capacidadGb, Types.INTEGER);
                    ps.setString(5, sim);
                    ps.setObject(6, proyectoId, Types.INTEGER);
                    ps.setString(7, textoGuardado);
                    ps.setInt(8, original.id());
                    ps.executeUpdate();
                }
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

    private static String normalizarTexto(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
    
    /** Abre una asignación con nombre en texto, desde hoy (fecha del servidor). */
    private static void crearAsignacionLibre(Connection cn, int telefonoId, String nombre) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO asignaciones_telefono (telefono_id, responsable_libre, fecha_inicio) VALUES (?,?,?)")) {
            ps.setInt(1, telefonoId);
            ps.setString(2, nombre);
            ps.setDate(3, Date.valueOf(hoyDelServidor(cn)));
            ps.executeUpdate();
        }
    }

    /** Nombre de quien tiene la asignación vigente (empleado o texto), o null si no hay. */
    private static String nombreAsignadoVigente(Connection cn, int telefonoId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT COALESCE(CONCAT(emp.nombres, ' ', emp.apellidos), asg.responsable_libre) "
              + "FROM asignaciones_telefono asg LEFT JOIN empleados emp ON emp.id = asg.empleado_id "
              + "WHERE asg.telefono_id = ? AND asg.fecha_fin IS NULL")) {
            ps.setInt(1, telefonoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    /** Eliminación definitiva (DELETE real). No se permite con responsable vigente: primero hay que finalizar la asignación. */
    public void eliminar(Telefono original, String motivo)throws SQLException{
        DataBaseConnection.transaccionSinResultado(cn->{
            bloquearVigente(cn, original );
            try(PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones_telefono WHERE telefono_id = ? AND fecha_fin IS NULL")){
                ps.setInt(1, original.id());
                try(ResultSet rs = ps.executeQuery()){
                    if(rs.next()) throw new ReglaNegocioException(
                    "El teléfono tiene un respaldo vigente. Finaliza la asignación antes de terminarlo. ");
                }
            }
            // se borra primero lo que depende del telefono, para no chocar con las llaves foraneas
            try(PreparedStatement ps = cn.prepareStatement(
                    "DELETE FROM asignaciones_telefono WHERE telefono_id = ?")){
                ps.setInt(1, original.id());
                ps.executeUpdate();
            }
            try(PreparedStatement ps = cn.prepareStatement(
                    "DELETE FROM lotes_importacion_telefonos_detalle WHERE telefono_id = ?")){
                ps.setInt(1, original.id());
                ps.executeUpdate();
            }
            try(PreparedStatement ps = cn.prepareStatement("DELETE FROM telefonos WHERE id = ?")){
                ps.setInt(1, original.id());
                ps.executeUpdate();
            }
        });
    }
    
    // ---------- asignaciones ----------

    /**
     * Valida y asigna en una transacción. Se bloquea la fila del teléfono (FOR UPDATE) para que dos
     * usuarios no lo asignen a la vez; además la BD tiene un UNIQUE que lo impide como última barrera.
     * Al asignar a un empleado interno se borra el responsable en texto (el empleado lo reemplaza).
     */
    public void asignar(int telefonoId, Integer empleadoId, String nombreLibre, LocalDate inicio, String observaciones) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                if (inicio.isAfter(hoyDelServidor(cn)))
                    throw new ReglaNegocioException("La fecha de inicio no puede ser futura.");
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT eliminado FROM telefonos WHERE id = ? FOR UPDATE")) {
                    ps.setInt(1, telefonoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ReglaNegocioException("El teléfono seleccionado no existe.");
                        if (rs.getBoolean(1)) throw new ReglaNegocioException("El teléfono seleccionado fue eliminado.");
                    }
                }
                if (empleadoId != null) {
                    try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM empleados WHERE id = ? AND activo = TRUE")) {
                        ps.setInt(1, empleadoId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new ReglaNegocioException("El empleado seleccionado no existe o está inactivo.");
                        }
                    }
                }
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT SUM(fecha_fin IS NULL), MAX(fecha_fin) FROM asignaciones_telefono WHERE telefono_id = ?")) {
                    ps.setInt(1, telefonoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) > 0) throw new ReglaNegocioException("Ese teléfono ya tiene una asignación vigente.");
                        Date ultimoFin = rs.getDate(2);
                        if (ultimoFin != null && inicio.isBefore(ultimoFin.toLocalDate()))
                            throw new ReglaNegocioException("La fecha de inicio no puede ser anterior al fin de la asignación previa ("
                                    + ultimoFin.toLocalDate() + ").");
                    }
                }
                try (PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO asignaciones_telefono (telefono_id, empleado_id, responsable_libre, fecha_inicio, observaciones) VALUES (?,?,?,?,?)")) {
                    ps.setInt(1, telefonoId);
                    ps.setObject(2, empleadoId, Types.INTEGER);
                    ps.setString(3, empleadoId == null ? nombreLibre : null);
                    ps.setDate(4, Date.valueOf(inicio));
                    ps.setString(5, observaciones);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = cn.prepareStatement("UPDATE telefonos SET responsable = NULL WHERE id = ?")) {
                    ps.setInt(1, telefonoId);
                    ps.executeUpdate();
                }
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

        /** Cierra la asignación hoy (o en su fecha de inicio si esta es futura). */
    public void finalizar(int asignacionId) throws SQLException {
        DataBaseConnection.ejecutarSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones_telefono SET fecha_fin = GREATEST(CURDATE(), fecha_inicio) "
                  + "WHERE id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, asignacionId);
                if (ps.executeUpdate() == 0) throw new ReglaNegocioException("La asignación ya estaba finalizada.");
            }
        });
    }

    /** Renueva: cierra hoy la asignación vigente y abre una nueva al mismo empleado desde hoy, en una sola transacción. */
    public void renovar(int telefonoId)throws SQLException{
        try{
            DataBaseConnection.transaccionSinResultado(cn -> {
                LocalDate hoy = hoyDelServidor(cn);
                Integer empleadoId;
                String responsableLibre;
                try(PreparedStatement ps = cn.prepareStatement(
                "SELECT empleado_id, responsable_libre FROM asignaciones_telefono "
                + "WHERE telefono_id = ? AND fecha_fin IS NULL FOR UPDATE")){
                 ps.setInt(1, telefonoId);
                try(ResultSet rs = ps.executeQuery()){
                    if (!rs.next()) throw new ReglaNegocioException("Ese telefono no tiene una asignación vigente.");
                     empleadoId = entero(rs, "empleado_id");
                     responsableLibre = rs.getString("responsable_libre");
                }
              }
                try(PreparedStatement ps = cn.prepareStatement(
                "UPDATE asignaciones_telefono SET fecha_fin =? WHERE telefono_id =? AND fecha_fin IS NULL")){
                    ps.setDate(1, Date.valueOf(hoy));
                    ps.setInt(2, telefonoId);
                    ps.executeUpdate();
                }
                try(PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO asignaciones_telefono (telefono_id, empleado_id, responsable_libre, fecha_inicio, observaciones) VALUES(?,?,?,?,?)")) {
                    ps.setInt(1, telefonoId);
                    ps.setObject(2, empleadoId, Types.INTEGER);
                    ps.setString(3, responsableLibre);
                    ps.setDate(4, Date.valueOf(hoy));
                    ps.setString(5, "Renovación");
                    ps.executeUpdate();
                }
            });
        } catch(SQLException e){
            traducir(e);
        }
    }

    // ---------- importación masiva ----------

    /**
     * Una sola transacción. Primero valida contra la BD (SIM ajena, número ambiguo); si hay errores no escribe nada.
     * Número existente -> actualiza sim/proyecto/responsable (lo vacío no borra lo que ya había). Número nuevo -> crea.
     */
        public ImportacionTelefonos.Resultado importar(List<ImportacionTelefonos.Fila> filas, String nombreArchivo) throws SQLException {
        final ImportacionTelefonos.Resultado[] res = new ImportacionTelefonos.Resultado[1];
        try {
            DataBaseConnection.transaccionSinResultado(cn -> res[0] = importarEn(cn, filas, nombreArchivo));
        } catch (SQLException e) {
            traducir(e);
        }
        return res[0];
    }

    public List<ImportacionTelefonos.LoteImportacion> listarLotesImportacion() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<ImportacionTelefonos.LoteImportacion> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT id, fecha_hora, archivo, creados, actualizados, revertido "
                  + "FROM lotes_importacion_telefonos ORDER BY fecha_hora DESC LIMIT 20");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new ImportacionTelefonos.LoteImportacion(
                        rs.getInt("id"), rs.getTimestamp("fecha_hora").toLocalDateTime(), rs.getString("archivo"),
                        rs.getInt("creados"), rs.getInt("actualizados"), rs.getBoolean("revertido")));
            }
            return lista;
        });
    }

        /** Revierte un lote. Si forzar=true, borra también el historial de asignación de lo CREADO antes de eliminarlo. */
    public ImportacionTelefonos.ResultadoReversion revertir(int loteId, boolean forzar) throws SQLException {
        final ImportacionTelefonos.ResultadoReversion[] res = new ImportacionTelefonos.ResultadoReversion[1];
        try {
            DataBaseConnection.transaccionSinResultado(cn -> res[0] = revertirEn(cn, loteId, forzar));
        } catch (SQLException e) {
            traducir(e);
        }
        return res[0];
    }

    private static ImportacionTelefonos.ResultadoReversion revertirEn(Connection cn, int loteId, boolean forzar) throws SQLException {
        boolean revertido;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT revertido FROM lotes_importacion_telefonos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, loteId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("Ese lote de importación no existe.");
                revertido = rs.getBoolean(1);
            }
        }
        if (revertido) throw new ReglaNegocioException("Esta importación ya fue revertida antes.");

        record Detalle(int telefonoId, String tipo, String sim, Integer proyectoId, String responsable) {}
        List<Detalle> detalles = new ArrayList<>();
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT telefono_id, tipo, sim_anterior, proyecto_id_anterior, responsable_anterior "
              + "FROM lotes_importacion_telefonos_detalle WHERE lote_id = ?")) {
            ps.setInt(1, loteId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) detalles.add(new Detalle(rs.getInt("telefono_id"), rs.getString("tipo"),
                        rs.getString("sim_anterior"), entero(rs, "proyecto_id_anterior"), rs.getString("responsable_anterior")));
            }
        }
        if (detalles.isEmpty()) throw new ReglaNegocioException("Ese lote de importación no tiene teléfonos registrados.");

        List<String> errores = new ArrayList<>();
        List<Integer> aEliminar = new ArrayList<>();
        for (Detalle d : detalles) {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT numero FROM telefonos WHERE id = ? FOR UPDATE")) {
                ps.setInt(1, d.telefonoId());
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) continue;   // ya no existe: no hay nada que revertir en esta fila
                    String numero = rs.getString("numero");
                    if ("CREADO".equals(d.tipo())) {
                        try (PreparedStatement chk = cn.prepareStatement(
                                "SELECT 1 FROM asignaciones_telefono WHERE telefono_id = ?")) {
                            chk.setInt(1, d.telefonoId());
                            try (ResultSet rsa = chk.executeQuery()) {
                                if (rsa.next() && !forzar) {
                                    errores.add("El teléfono " + numero + " ya tiene historial de asignación; no se puede revertir su creación.");
                                    continue;
                                }
                            }
                        }
                        aEliminar.add(d.telefonoId());
                    }
                }
            }
        }
        if (!errores.isEmpty()) return new ImportacionTelefonos.ResultadoReversion(0, 0, errores);

        int eliminados = 0, restaurados = 0;
        try (PreparedStatement borrarAsig = cn.prepareStatement("DELETE FROM asignaciones_telefono WHERE telefono_id = ?");
             PreparedStatement del = cn.prepareStatement("DELETE FROM telefonos WHERE id = ?");
             PreparedStatement upd = cn.prepareStatement(
                "UPDATE telefonos SET sim = ?, proyecto_id = ?, responsable = ? WHERE id = ?")) {
            for (Detalle d : detalles) {
                if ("CREADO".equals(d.tipo())) {
                    if (aEliminar.contains(d.telefonoId())) {
                        if (forzar) {
                            borrarAsig.setInt(1, d.telefonoId());
                            borrarAsig.executeUpdate();
                        }
                        del.setInt(1, d.telefonoId());
                        if (del.executeUpdate() > 0) eliminados++;
                    }
                } else {
                    upd.setString(1, d.sim());
                    upd.setObject(2, d.proyectoId(), Types.INTEGER);
                    upd.setString(3, d.responsable());
                    upd.setInt(4, d.telefonoId());
                    if (upd.executeUpdate() > 0) restaurados++;
                }
            }
        }
       try (PreparedStatement ps = cn.prepareStatement(
             "UPDATE lotes_importacion_telefonos SET revertido = 1, fecha_hora_reversion = NOW() WHERE id = ?")) {
            ps.setInt(1, loteId);
            ps.executeUpdate();
        }
        return new ImportacionTelefonos.ResultadoReversion(eliminados, restaurados, List.of());
    }
    

        private static ImportacionTelefonos.Resultado importarEn(Connection cn, List<ImportacionTelefonos.Fila> filas, String nombreArchivo)
            throws SQLException {
        // 1) Estado actual (se bloquean las filas para que nadie edite a la vez)
        Map<String, Integer> porNumero = new HashMap<>();
        Set<String> ambiguos = new HashSet<>();
        Map<String, Integer> duenoSim = new HashMap<>();
        try (PreparedStatement ps = cn.prepareStatement("SELECT id, numero, sim, eliminado FROM telefonos FOR UPDATE");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt("id");
                String sim = rs.getString("sim");
                if (sim != null) duenoSim.put(sim.toUpperCase(), id);
                String numero = rs.getString("numero");
                if (numero == null || rs.getBoolean("eliminado")) continue;
                String clave = ImportacionTelefonos.clave(numero);
                if (clave.isEmpty()) continue;
                if (porNumero.putIfAbsent(clave, id) != null) ambiguos.add(clave);
            }
        }
        Map<String, Integer> proyectos = new HashMap<>();
        try (PreparedStatement ps = cn.prepareStatement("SELECT id, nombre FROM proyectos");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) proyectos.put(ImportacionTelefonos.normalizar(rs.getString(2)), rs.getInt(1));
        }

        // 2) Validación contra la BD (sin escribir)
        List<String> errores = new ArrayList<>();
        for (ImportacionTelefonos.Fila f : filas) {
            String clave = ImportacionTelefonos.clave(f.numero());
            if (ambiguos.contains(clave)) {
                errores.add("Fila " + f.fila() + ": hay más de un teléfono registrado con ese número; corrígelo en la pantalla de Teléfonos.");
                continue;
            }
            Integer existente = porNumero.get(clave);
            if (f.sim() != null) {
                Integer dueno = duenoSim.get(f.sim());
                if (dueno != null && !dueno.equals(existente))
                    errores.add("Fila " + f.fila() + ": la SIM " + f.sim() + " ya pertenece a otro teléfono (puede estar eliminado).");
            }
        }
        if (!errores.isEmpty()) return new ImportacionTelefonos.Resultado(0, 0, null, errores);

        // 3) Lote (para poder revertir esta importación después)
        int loteId;
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO lotes_importacion_telefonos (archivo) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nombreArchivo);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("No se obtuvo el id del lote de importación.");
                loteId = keys.getInt(1);
            }
        }

        // 4) Escritura
        int creados = 0, actualizados = 0;
        int estadoId = estadoInicial(cn);
        try (PreparedStatement sel = cn.prepareStatement(
                "SELECT sim, proyecto_id, responsable FROM telefonos WHERE id = ?");
             PreparedStatement upd = cn.prepareStatement(
                "UPDATE telefonos SET sim = COALESCE(?, sim), proyecto_id = COALESCE(?, proyecto_id), "
              + "responsable = COALESCE(?, responsable) WHERE id = ?");
             PreparedStatement ins = cn.prepareStatement(
                "INSERT INTO telefonos (numero, sim, proyecto_id, responsable, estado_funcional_id) VALUES (?,?,?,?,?)",
                Statement.RETURN_GENERATED_KEYS);
             PreparedStatement detalle = cn.prepareStatement(
                "INSERT INTO lotes_importacion_telefonos_detalle "
              + "(lote_id, telefono_id, tipo, sim_anterior, proyecto_id_anterior, responsable_anterior) VALUES (?,?,?,?,?,?)")) {
            for (ImportacionTelefonos.Fila f : filas) {
                Integer proyectoId = null;
                if (f.proyecto() != null) {
                    String k = ImportacionTelefonos.normalizar(f.proyecto());
                    proyectoId = proyectos.get(k);
                    if (proyectoId == null) {
                        proyectoId = insertarProyecto(cn, f.proyecto());
                        proyectos.put(k, proyectoId);
                    }
                }
                Integer existente = porNumero.get(ImportacionTelefonos.clave(f.numero()));
                if (existente != null) {
                    String simAnterior = null, responsableAnterior = null;
                    Integer proyectoIdAnterior = null;
                    sel.setInt(1, existente);
                    try (ResultSet rs = sel.executeQuery()) {
                        if (rs.next()) {
                            simAnterior = rs.getString("sim");
                            proyectoIdAnterior = entero(rs, "proyecto_id");
                            responsableAnterior = rs.getString("responsable");
                        }
                    }
                    upd.setString(1, f.sim());
                    upd.setObject(2, proyectoId, Types.INTEGER);
                    upd.setString(3, f.responsable());
                    upd.setInt(4, existente);
                    upd.executeUpdate();

                    detalle.setInt(1, loteId);
                    detalle.setInt(2, existente);
                    detalle.setString(3, "ACTUALIZADO");
                    detalle.setString(4, simAnterior);
                    detalle.setObject(5, proyectoIdAnterior, Types.INTEGER);
                    detalle.setString(6, responsableAnterior);
                    detalle.executeUpdate();
                    actualizados++;
                } else {
                    ins.setString(1, f.numero());
                    ins.setString(2, f.sim());
                    ins.setObject(3, proyectoId, Types.INTEGER);
                    ins.setString(4, f.responsable());
                    ins.setInt(5, estadoId);
                    ins.executeUpdate();
                    int nuevoId;
                    try (ResultSet keys = ins.getGeneratedKeys()) {
                        if (!keys.next()) throw new SQLException("No se obtuvo el id del teléfono creado.");
                        nuevoId = keys.getInt(1);
                    }
                    detalle.setInt(1, loteId);
                    detalle.setInt(2, nuevoId);
                    detalle.setString(3, "CREADO");
                    detalle.setNull(4, Types.VARCHAR);
                    detalle.setNull(5, Types.INTEGER);
                    detalle.setNull(6, Types.VARCHAR);
                    detalle.executeUpdate();
                    creados++;
                }
            }
        }
        try (PreparedStatement upd = cn.prepareStatement(
                "UPDATE lotes_importacion_telefonos SET creados = ?, actualizados = ? WHERE id = ?")) {
            upd.setInt(1, creados);
            upd.setInt(2, actualizados);
            upd.setInt(3, loteId);
            upd.executeUpdate();
        }
        return new ImportacionTelefonos.Resultado(creados, actualizados, loteId, List.of());
    }

    // ---------- auxiliares ----------
    
    
        
    private static int insertarProyecto(Connection cn, String nombre) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO proyectos (nombre) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, nombre);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) throw new SQLException("No se obtuvo el id del proyecto creado.");
                return keys.getInt(1);
            }
        }
    }

    private static Telefono mapear(ResultSet rs) throws SQLException {
        Date inicio = rs.getDate("fecha_inicio");
        return new Telefono(rs.getInt("id"), rs.getString("imei"), entero(rs, "marca_id"), rs.getString("marca"),
                rs.getString("numero"), entero(rs, "capacidad_gb"), rs.getString("sim"),
                entero(rs, "proyecto_id"), rs.getString("proyecto"), rs.getString("responsable"),
                entero(rs, "asignacion_id"), entero(rs, "empleado_id"), rs.getString("empleado"),
                inicio == null ? null : inicio.toLocalDate());
    }

    private static Integer entero(ResultSet rs, String columna) throws SQLException {
        int v = rs.getInt(columna);
        return rs.wasNull() ? null : v;
    }

    private static void exigirMarca(Connection cn, int marcaId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM marcas WHERE id = ?")) {
            ps.setInt(1, marcaId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("La marca seleccionada no existe.");
            }
        }
    }

    private static void exigirProyecto(Connection cn, int proyectoId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM proyectos WHERE id = ?")) {
            ps.setInt(1, proyectoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("El proyecto seleccionado no existe.");
            }
        }
    }

    /** Bloquea el teléfono y verifica que no esté eliminado y siga igual a lo que el usuario veía. */
    private static void bloquearVigente(Connection cn, Telefono original) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT imei, marca_id, numero, capacidad_gb, sim, proyecto_id, responsable, eliminado "
              + "FROM telefonos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, original.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean("eliminado"))
                    throw new ReglaNegocioException("El teléfono ya no existe (otro usuario pudo eliminarlo). Actualiza la lista.");
                if (!Objects.equals(rs.getString("imei"), original.imei())
                        || !Objects.equals(entero(rs, "marca_id"), original.marcaId())
                        || !Objects.equals(rs.getString("numero"), original.numero())
                        || !Objects.equals(entero(rs, "capacidad_gb"), original.capacidadGb())
                        || !Objects.equals(rs.getString("sim"), original.sim())
                        || !Objects.equals(entero(rs, "proyecto_id"), original.proyectoId())
                        || !Objects.equals(rs.getString("responsable"), original.responsable()))
                    throw new ReglaNegocioException("Otro usuario modificó este teléfono mientras lo tenías abierto. "
                            + "Actualiza la lista y vuelve a intentarlo.");
            }
        }
    }

    private static LocalDate hoyDelServidor(Connection cn) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT CURDATE()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getDate(1).toLocalDate();
        }
    }

    /** Convierte los errores de las restricciones de la BD en mensajes para el usuario; el resto se relanza. */
    private static void traducir(SQLException e) throws SQLException {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (e.getErrorCode() == 1062 && m.contains("uq_telefonos_imei"))
            throw new ReglaNegocioException("Ya existe un teléfono con ese IMEI (puede estar eliminado).");
        if (e.getErrorCode() == 1062 && m.contains("uq_telefonos_sim"))
            throw new ReglaNegocioException("Ya existe un teléfono con esa SIM (puede estar eliminado).");
        if (e.getErrorCode() == 1062 && m.contains("uq_proyectos_nombre"))
            throw new ReglaNegocioException("Ya existe un proyecto con ese nombre.");
        if (e.getErrorCode() == 1062 && m.contains("uq_un_vigente"))
            throw new ReglaNegocioException("Ese teléfono ya tiene una asignación vigente.");
        if (e.getErrorCode() == 3819)
            throw new ReglaNegocioException("Los datos del teléfono no cumplen las restricciones (IMEI de 15 dígitos y capacidad mayor que 0).");
        throw e;
    }
}