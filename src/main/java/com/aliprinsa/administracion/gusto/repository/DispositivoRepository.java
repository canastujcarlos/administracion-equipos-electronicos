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
import java.util.List;
import java.util.Set;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Dispositivo;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Acceso a datos de "otros dispositivos". Escribe solo en dispositivos, asignaciones_dispositivo,
 * tipos_dispositivo, marcas, sedes y ubicaciones; LEE estados y empleados. No toca equipos ni teléfonos.
 */
public class DispositivoRepository {
    
    /** Responsable de la asignación vigente: el empleado, o el nombre escrito a mano. */
    private static final String RESPONSABLE_SQL =
          "COALESCE(CONCAT(emp.nombres, ' ', emp.apellidos) COLLATE utf8mb4_unicode_ci, "
        + "asg.responsable_libre COLLATE utf8mb4_unicode_ci)";

    private static final String SELECT_BASE =
          "SELECT d.id, d.codigo_inventario, d.tipo_dispositivo_id, td.nombre AS tipo, "
        + "       d.marca_id, m.nombre AS marca, d.modelo, d.numero_serie, d.ip_address, "
        + "       d.ubicacion_id, ub.nombre AS ubicacion, s.nombre AS sede, "
        + "       d.estado_fisico_id, ef.nombre AS estado_fisico, "
        + "       d.estado_funcional_id, efu.nombre AS estado_funcional, d.requiere_atencion, "
        + "       d.observaciones, "
        + "       " + RESPONSABLE_SQL + " AS responsable, "
        + "       asg.id AS asignacion_id, asg.empleado_id "
        + "FROM dispositivos d "
        + "JOIN tipos_dispositivo td ON td.id = d.tipo_dispositivo_id "
        + "JOIN marcas m ON m.id = d.marca_id "
        + "LEFT JOIN ubicaciones ub ON ub.id = d.ubicacion_id "
        + "LEFT JOIN sedes s ON s.id = ub.sede_id "
        + "JOIN estados_fisicos ef ON ef.id = d.estado_fisico_id "
        + "JOIN estados_funcionales efu ON efu.id = d.estado_funcional_id "
        + "LEFT JOIN asignaciones_dispositivo asg ON asg.dispositivo_id = d.id AND asg.fecha_fin IS NULL "
        + "LEFT JOIN empleados emp ON emp.id = asg.empleado_id ";

    private static final String SQL_INSERT =
          "INSERT INTO dispositivos (codigo_inventario, tipo_dispositivo_id, marca_id, modelo, numero_serie, "
        + "ip_address, ubicacion_id, estado_fisico_id, estado_funcional_id, requiere_atencion, "
        + "observaciones) VALUES (?,?,?,?,?,?,?,?,?,?,?)";

    private static final String SQL_UPDATE =
          "UPDATE dispositivos SET codigo_inventario=?, tipo_dispositivo_id=?, marca_id=?, modelo=?, "
        + "numero_serie=?, ip_address=?, ubicacion_id=?, estado_fisico_id=?, estado_funcional_id=?, "
        + "requiere_atencion=?, observaciones=? WHERE id=?";

    // ---------- consultas ----------

    /** texto, tipoId y estadoFuncionalId son filtros opcionales (null o 0 = sin filtro). */
    public List<Dispositivo> listar(String texto, Integer tipoId, Integer estadoFuncionalId) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE d.eliminado = 0 ");
        List<Object> params = new ArrayList<>();

        if (texto != null && !texto.isBlank()) {
            sql.append("AND (d.codigo_inventario LIKE ? OR d.modelo LIKE ? OR d.numero_serie LIKE ? "
                     + "OR d.ip_address LIKE ? OR m.nombre LIKE ? "
                     + "OR " + RESPONSABLE_SQL + " LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 6; i++) params.add(like);
        }
        if (tipoId != null && tipoId > 0) {
            sql.append("AND d.tipo_dispositivo_id = ? ");
            params.add(tipoId);
        }
        if (estadoFuncionalId != null && estadoFuncionalId > 0) {
            sql.append("AND d.estado_funcional_id = ? ");
            params.add(estadoFuncionalId);
        }
        sql.append("ORDER BY d.codigo_inventario");
        final String consulta = sql.toString();

        return DataBaseConnection.ejecutar(cn -> {
            List<Dispositivo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(consulta)) {
                for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(mapear(rs));
                }
            }
            return lista;
        });
    }

    public List<Catalogo> catalogo(String tabla) throws SQLException {
        // lista blanca: el nombre de tabla no se puede parametrizar (evita SQL injection)
        Set<String> permitidas = Set.of("tipos_dispositivo", "marcas", "sedes", "estados_fisicos", "estados_funcionales");
        if (!permitidas.contains(tabla)) throw new IllegalArgumentException("Catalogo no permitido: " + tabla);
        final String sql = "SELECT id, nombre FROM " + tabla + " ORDER BY nombre";

        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new Catalogo(rs.getInt("id"), rs.getString("nombre")));
            }
            return lista;
        });
    }

    /** Ubicaciones de una sede (sugerencias del combo). */
    public List<Catalogo> ubicacionesPorSede(int sedeId) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT id, nombre FROM ubicaciones WHERE sede_id = ? ORDER BY nombre")) {
                ps.setInt(1, sedeId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(new Catalogo(rs.getInt("id"), rs.getString("nombre")));
                }
            }
            return lista;
        });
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

    /** Duplicados de codigo_inventario o numero_serie (excluye al propio dispositivo al editar). Incluye eliminados. */
    public boolean existe(String campo, String valor, Integer excluirId) throws SQLException {
        Set<String> permitidos = Set.of("codigo_inventario", "numero_serie");
        if (!permitidos.contains(campo)) throw new IllegalArgumentException("Campo no permitido: " + campo);
        final String sql = "SELECT 1 FROM dispositivos WHERE " + campo + " = ? AND id <> ?";

        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setString(1, valor);
                ps.setInt(2, excluirId == null ? -1 : excluirId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

    // ---------- catálogos editables (tipo y marca) ----------

    /** Devuelve el tipo existente (sin distinguir mayúsculas, por la collation) o lo crea. */
    public Catalogo obtenerOCrearTipo(String nombre) throws SQLException {
        return obtenerOCrear("tipos_dispositivo", nombre);
    }

    public Catalogo obtenerOCrearMarca(String nombre) throws SQLException {
        return obtenerOCrear("marcas", nombre);
    }

    private Catalogo obtenerOCrear(String tabla, String nombre) throws SQLException {
        if (!Set.of("tipos_dispositivo", "marcas").contains(tabla)) throw new IllegalArgumentException(tabla);
        final Catalogo[] res = {null};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("SELECT id, nombre FROM " + tabla + " WHERE nombre = ? FOR UPDATE")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { res[0] = new Catalogo(rs.getInt(1), rs.getString(2)); return; }   // se usa el nombre ya guardado
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO " + tabla + " (nombre) VALUES (?)", Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, nombre);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id creado en " + tabla + ".");
                    res[0] = new Catalogo(keys.getInt(1), nombre);
                }
            }
        });
        return res[0];
    }

    // ---------- altas, cambios, baja, recuperación, eliminación ----------

    public void insertar(Dispositivo d) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                validarEstadoFuncional(cn, null, d.estadoFuncionalId());   // un dispositivo nuevo no nace de baja
                Integer ubicacionId = resolverUbicacion(cn, d.sede(), d.ubicacion());
                try (PreparedStatement ps = cn.prepareStatement(SQL_INSERT)) {
                    enlazar(ps, d, ubicacionId);
                    ps.executeUpdate();
                }
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

    public void actualizar(Dispositivo d) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                validarEstadoFuncional(cn, d.id(), d.estadoFuncionalId());  // la baja/recuperación solo por sus botones
                Integer ubicacionId = resolverUbicacion(cn, d.sede(), d.ubicacion());
                try (PreparedStatement ps = cn.prepareStatement(SQL_UPDATE)) {
                    int i = enlazar(ps, d, ubicacionId);
                    ps.setInt(i, d.id());
                    ps.executeUpdate();
                }
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

    /** Baja lógica: pasa a 'BAJA' y cierra su asignación vigente. Devuelve false si ya estaba de baja. */
    public boolean darDeBaja(int dispositivoId) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            int filas;
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE dispositivos SET estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA') "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id <> "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
                ps.setInt(1, dispositivoId);
                filas = ps.executeUpdate();
            }
            if (filas == 0) {
                try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM dispositivos WHERE id = ? AND eliminado = 0")) {
                    ps.setInt(1, dispositivoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ReglaNegocioException("El dispositivo ya no existe o fue eliminado. Actualiza la lista.");
                    }
                }
                return;   // existe y ya estaba de baja
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones_dispositivo SET fecha_fin = GREATEST(CURDATE(), fecha_inicio), cerrada_por_baja = 1 "
                  + "WHERE dispositivo_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, dispositivoId);
                ps.executeUpdate();
            }
            aplicada[0] = true;
        });
        return aplicada[0];
    }

    /** Recupera un dispositivo de baja, lo deja en el estado indicado y reabre la asignación que cerró la baja. */
    public boolean recuperar(int dispositivoId, int estadoFuncionalId) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE dispositivos SET estado_funcional_id = ? "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA') "
                  + "AND ? <> (SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
                ps.setInt(1, estadoFuncionalId);
                ps.setInt(2, dispositivoId);
                ps.setInt(3, estadoFuncionalId);
                aplicada[0] = ps.executeUpdate() > 0;
            }
            if (!aplicada[0]) return;

            boolean yaTieneVigente;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones_dispositivo WHERE dispositivo_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, dispositivoId);
                try (ResultSet rs = ps.executeQuery()) {
                    yaTieneVigente = rs.next();
                }
            }
            if (!yaTieneVigente) {
                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE asignaciones_dispositivo SET fecha_fin = NULL, cerrada_por_baja = 0 "
                      + "WHERE id = (SELECT id FROM (SELECT id FROM asignaciones_dispositivo "
                      + "WHERE dispositivo_id = ? AND cerrada_por_baja = 1 ORDER BY id DESC LIMIT 1) t)")) {
                    ps.setInt(1, dispositivoId);
                    ps.executeUpdate();
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones_dispositivo SET cerrada_por_baja = 0 "
                  + "WHERE dispositivo_id = ? AND cerrada_por_baja = 1")) {
                ps.setInt(1, dispositivoId);
                ps.executeUpdate();
            }
        });
        return aplicada[0];
    }

    /** Eliminación lógica: solo si está de baja y no fue eliminado antes. */
    public boolean eliminar(int dispositivoId, String motivo) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE dispositivos SET eliminado = 1, motivo_eliminacion = ?, fecha_eliminacion = CURDATE() "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
                ps.setString(1, motivo);
                ps.setInt(2, dispositivoId);
                aplicada[0] = ps.executeUpdate() > 0;
            }
        });
        return aplicada[0];
    }
    
    /*
    este metodo borra una sede del catalogo. La FK de ubicaciones (restrict )
    impide borrarla si tiene ubicaciones; eso se traduce abajo.
    */
    public boolean eliminarSede(int sedeId) throws SQLException {
        try {
            return DataBaseConnection.ejecutar(cn -> {
                try (PreparedStatement ps = cn.prepareStatement("DELETE FROM sedes WHERE id = ?")) {
                    ps.setInt(1, sedeId);
                    return ps.executeUpdate() > 0;
                }
            });
        } catch (SQLException e) {
            traducir(e);
            return false;   // nunca se alcanza: traducir() siempre lanza
        }
    }

    // ---------- asignaciones ----------

    /**
     * Valida y asigna en una transacción. Bloquea la fila del dispositivo (FOR UPDATE) para que dos
     * usuarios no lo asignen a la vez; la BD tiene además un UNIQUE de una asignación vigente por dispositivo.
     */
    public void asignar(int dispositivoId, Integer empleadoId, String responsableLibre,
                        LocalDate inicio, String observaciones) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                if (inicio.isAfter(hoyDelServidor(cn)))
                    throw new ReglaNegocioException("La fecha de inicio no puede ser futura.");
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT d.eliminado, efu.codigo FROM dispositivos d "
                      + "JOIN estados_funcionales efu ON efu.id = d.estado_funcional_id "
                      + "WHERE d.id = ? FOR UPDATE OF d")) {
                    ps.setInt(1, dispositivoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ReglaNegocioException("El dispositivo seleccionado no existe.");
                        if (rs.getBoolean(1)) throw new ReglaNegocioException("El dispositivo seleccionado fue eliminado.");
                        if (!"OPERATIVO".equals(rs.getString(2)))
                            throw new ReglaNegocioException("Solo se pueden asignar dispositivos en estado operativo.");
                    }
                }
                // Solo se valida el empleado si se eligió uno de la lista; si no, es un nombre escrito a mano
                if (empleadoId != null) {
                    try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM empleados WHERE id = ? AND activo = TRUE")) {
                        ps.setInt(1, empleadoId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new ReglaNegocioException("El empleado seleccionado no existe o está inactivo.");
                        }
                    }
                }
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT SUM(fecha_fin IS NULL), MAX(fecha_fin) FROM asignaciones_dispositivo WHERE dispositivo_id = ?")) {
                    ps.setInt(1, dispositivoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) > 0) throw new ReglaNegocioException("Ese dispositivo ya tiene una asignación vigente.");
                        Date ultimoFin = rs.getDate(2);
                        if (ultimoFin != null && inicio.isBefore(ultimoFin.toLocalDate()))
                            throw new ReglaNegocioException("La fecha de inicio no puede ser anterior al fin de la asignación previa ("
                                    + ultimoFin.toLocalDate() + ").");
                    }
                }
                try (PreparedStatement ps = cn.prepareStatement(
                        "INSERT INTO asignaciones_dispositivo (dispositivo_id, empleado_id, responsable_libre, fecha_inicio, observaciones) "
                      + "VALUES (?,?,?,?,?)")) {
                    ps.setInt(1, dispositivoId);
                    setIntNullable(ps, 2, empleadoId);
                    ps.setString(3, empleadoId == null ? responsableLibre : null);
                    ps.setDate(4, Date.valueOf(inicio));
                    ps.setString(5, observaciones);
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
                    "UPDATE asignaciones_dispositivo SET fecha_fin = GREATEST(CURDATE(), fecha_inicio) "
                  + "WHERE id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, asignacionId);
                if (ps.executeUpdate() == 0) throw new ReglaNegocioException("La asignación ya estaba finalizada.");
            }
        });
    }

    // ---------- auxiliares (reciben la conexión de la tarea en curso) ----------

    /**
     * La BAJA y la RECUPERACIÓN solo ocurren por darDeBaja() y recuperar() (que cierran y reabren la asignación).
     * Al guardar el formulario: uno nuevo no nace de baja; uno activo no pasa a baja; uno de baja no sale de baja;
     * uno eliminado o inexistente no se edita. Bloquea la fila (FOR UPDATE). dispositivoId null = alta.
     */
    private void validarEstadoFuncional(Connection cn, Integer dispositivoId, int nuevoEstadoId) throws SQLException {
        boolean nuevoEsBaja;
        try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM estados_funcionales WHERE id = ? AND codigo = 'BAJA'")) {
            ps.setInt(1, nuevoEstadoId);
            try (ResultSet rs = ps.executeQuery()) {
                nuevoEsBaja = rs.next();
            }
        }
        if (dispositivoId == null) {
            if (nuevoEsBaja)
                throw new ReglaNegocioException("Un dispositivo nuevo no puede registrarse dado de baja. Guárdalo y luego usa \"Dar de baja\".");
            return;
        }
        boolean actualEsBaja;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT efu.codigo, d.eliminado FROM dispositivos d "
              + "JOIN estados_funcionales efu ON efu.id = d.estado_funcional_id "
              + "WHERE d.id = ? FOR UPDATE OF d")) {
            ps.setInt(1, dispositivoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean(2))
                    throw new ReglaNegocioException("El dispositivo ya no existe o fue eliminado por otro usuario.");
                actualEsBaja = "BAJA".equals(rs.getString(1));
            }
        }
        if (nuevoEsBaja && !actualEsBaja)
            throw new ReglaNegocioException("Para dar de baja un dispositivo usa el botón \"Dar de baja\": así también se cierra su asignación.");
        if (!nuevoEsBaja && actualEsBaja)
            throw new ReglaNegocioException("El dispositivo está dado de baja. Usa el botón \"Recuperar\" para devolverlo a servicio.");
    }

    /** Parámetros comunes de INSERT y UPDATE (12). Devuelve el siguiente índice libre. */
    private int enlazar(PreparedStatement ps, Dispositivo d, Integer ubicacionId) throws SQLException {
        int i = 1;
        ps.setString(i++, d.codigoInventario());
        ps.setInt(i++, d.tipoId());
        ps.setInt(i++, d.marcaId());
        ps.setString(i++, d.modelo());
        ps.setString(i++, d.numeroSerie());          // null permitido (UNIQUE admite varios NULL)
        ps.setString(i++, d.ipAddress());
        setIntNullable(ps, i++, ubicacionId);
        ps.setInt(i++, d.estadoFisicoId());
        ps.setInt(i++, d.estadoFuncionalId());
        ps.setBoolean(i++, d.requiereAtencion());
        ps.setString(i++, d.observaciones());
        return i;
    }

    /** Sede y ubicación escritas a mano: devuelve el id de la ubicación, creando sede y/o ubicación si no existen. */
    private Integer resolverUbicacion(Connection cn, String sede, String ubicacion) throws SQLException {
        if (ubicacion == null) return null;
        if (sede == null) throw new ReglaNegocioException("Indica la sede de la ubicación.");
        int sedeId = upsertId(cn,
                "INSERT INTO sedes (nombre) VALUES (?) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)", sede, null);
        return upsertId(cn,
                "INSERT INTO ubicaciones (nombre, sede_id) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)",
                ubicacion, sedeId);
    }

    private int upsertId(Connection cn, String sql, String nombre, Integer sedeId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setString(1, nombre);
            if (sedeId != null) ps.setInt(2, sedeId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = cn.prepareStatement("SELECT LAST_INSERT_ID()");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        }
        throw new SQLException("No se pudo obtener el id de \"" + nombre + "\".");
    }

    private static Dispositivo mapear(ResultSet rs) throws SQLException {
        return new Dispositivo(
                rs.getInt("id"),
                rs.getString("codigo_inventario"),
                rs.getInt("tipo_dispositivo_id"), rs.getString("tipo"),
                rs.getInt("marca_id"), rs.getString("marca"),
                rs.getString("modelo"),
                rs.getString("numero_serie"),
                rs.getString("ip_address"),
                intONull(rs, "ubicacion_id"), rs.getString("ubicacion"),
                rs.getString("sede"),
                rs.getInt("estado_fisico_id"), rs.getString("estado_fisico"),
                rs.getInt("estado_funcional_id"), rs.getString("estado_funcional"),
                rs.getBoolean("requiere_atencion"),
                rs.getString("observaciones"),
                rs.getString("responsable"),
                intONull(rs, "asignacion_id"),
                intONull(rs, "empleado_id"));
    }

    private static LocalDate hoyDelServidor(Connection cn) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT CURDATE()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getDate(1).toLocalDate();
        }
    }

    /** Convierte los errores de restricciones de la BD en mensajes para el usuario; el resto se relanza. */
    private static void traducir(SQLException e) throws SQLException {
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (e.getErrorCode() == 1451)
            throw new ReglaNegocioException("No se puede eliminar: hay una o más ubicaciones registradas en esta sede. Elimínalas de primero.");
        if (e.getErrorCode() == 1062 && m.contains("uq_dispositivos_codigo"))
            throw new ReglaNegocioException("Ya existe un dispositivo con ese código de inventario (puede estar eliminado).");
        if (e.getErrorCode() == 1062 && m.contains("uq_dispositivos_serie"))
            throw new ReglaNegocioException("Ya existe un dispositivo con ese número de serie (puede estar eliminado).");
        if (e.getErrorCode() == 1062)
            throw new ReglaNegocioException("Otro usuario acaba de registrar o asignar este dispositivo. Actualiza e inténtalo de nuevo.");
        if (e.getErrorCode() == 1452)
            throw new ReglaNegocioException("Alguno de los datos elegidos (tipo, marca, estado o empleado) ya no existe. Actualiza e inténtalo de nuevo.");
        throw e;
    }

    private static Integer intONull(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static void setIntNullable(PreparedStatement ps, int idx, Integer v) throws SQLException {
        if (v == null) ps.setNull(idx, Types.INTEGER); else ps.setInt(idx, v);
    }
}