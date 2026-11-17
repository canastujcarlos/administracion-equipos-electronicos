package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.model.Asignacion;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class AsignacionRepository {

    private static final String SELECT_BASE =
          "SELECT a.id, a.equipo_id, eq.codigo_inventario, CONCAT(m.nombre, ' ', eq.modelo) AS equipo, "
        + "       a.empleado_id, CONCAT(emp.nombres, ' ', emp.apellidos) AS empleado, "
        + "       d.nombre AS departamento, a.fecha_inicio, a.fecha_fin, a.observaciones "
        + "FROM asignaciones a "
        + "JOIN equipos eq ON eq.id = a.equipo_id "
        + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
        + "JOIN marcas m ON m.id = eq.marca_id "
        + "JOIN empleados emp ON emp.id = a.empleado_id "
        + "JOIN departamentos d ON d.id = emp.departamento_id ";

    /** vigente: true = solo vigentes, false = solo finalizadas, null = todas. */
    public List<Asignacion> listar(String texto, Boolean vigente) throws SQLException {
        // Esta pantalla es de computadoras: las asignaciones de dispositivos y telefonos viven en sus modulos
        StringBuilder sql = new StringBuilder(SELECT_BASE)
                .append("WHERE te.nombre IN ").append(TiposEquipo.SQL_IN).append(" ");
        List<Object> params = new ArrayList<>();

        if (texto != null && !texto.isBlank()) {
            sql.append("AND (eq.codigo_inventario LIKE ? OR eq.modelo LIKE ? OR m.nombre LIKE ? "
                     + "OR CONCAT(emp.nombres, ' ', emp.apellidos) LIKE ? OR d.nombre LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 5; i++) params.add(like);
        }
        if (vigente != null) {
            sql.append(vigente ? "AND a.fecha_fin IS NULL " : "AND a.fecha_fin IS NOT NULL ");
        }
        sql.append("ORDER BY (a.fecha_fin IS NULL) DESC, a.fecha_inicio DESC, a.id DESC");
        final String consulta = sql.toString();

        return DataBaseConnection.ejecutar(cn -> {
            List<Asignacion> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(consulta)) {
                for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(mapear(rs));
                }
            }
            return lista;
        });
    }

    /** Equipos operativos que no tienen asignación vigente. */
    public List<Catalogo> equiposDisponibles() throws SQLException {
        return catalogo("SELECT eq.id, CONCAT(eq.codigo_inventario, ' · ', m.nombre, ' ', eq.modelo) AS nombre "
                      + "FROM equipos eq "
                      + "JOIN marcas m ON m.id = eq.marca_id "
                      + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
                      + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
                      + "WHERE efu.codigo = 'OPERATIVO' AND te.nombre IN " + TiposEquipo.SQL_IN + " "
                      + "AND NOT EXISTS (SELECT 1 FROM asignaciones a WHERE a.equipo_id = eq.id AND a.fecha_fin IS NULL) "
                      + "ORDER BY eq.codigo_inventario");
    }

    public List<Catalogo> empleadosActivos() throws SQLException {
        return catalogo("SELECT id, CONCAT(nombres, ' ', apellidos) AS nombre "
                      + "FROM empleados WHERE activo = TRUE ORDER BY nombres, apellidos");
    }

    public List<Catalogo> departamentos() throws SQLException {
        return catalogo("SELECT id, nombre FROM departamentos ORDER BY nombre");
    }

    public boolean existeCorreo(String correo) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM empleados WHERE correo = ?")) {
                ps.setString(1, correo);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

    public boolean existeEmpleado(String nombres, String apellidos, int departamentoId) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM empleados WHERE nombres = ? AND apellidos = ? AND departamento_id = ?")) {
                ps.setString(1, nombres);
                ps.setString(2, apellidos);
                ps.setInt(3, departamentoId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

    /** Crea un empleado SIN cuenta de acceso (solo fila en empleados). Devuelve su id. */
    public int crearEmpleado(String nombres, String apellidos, String correo, int departamentoId) throws SQLException {
        final int[] id = {0};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO empleados (nombres, apellidos, correo, departamento_id) VALUES (?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, nombres);
                ps.setString(2, apellidos);
                ps.setString(3, correo);          // puede ser null
                ps.setInt(4, departamentoId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id del empleado creado.");
                    id[0] = keys.getInt(1);
                }
            }
        });
        return id[0];
    }

    /**
     * Valida y crea la asignación en una transacción. Se bloquea la fila del equipo
     * (FOR UPDATE) para que, si dos usuarios asignan el mismo equipo desde PCs distintas
     * al mismo tiempo, el segundo espere y vea la asignación del primero.
     */
    public void insertar(int equipoId, int empleadoId, LocalDate inicio, String observaciones) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            if (inicio.isAfter(hoyDelServidor(cn)))
                throw new ReglaNegocioException("La fecha de inicio no puede ser futura.");
            // Bloquea la fila del equipo (solo equipos, no el catálogo de estados) y lee su estado actual
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT efu.codigo, efu.nombre FROM equipos eq "
                  + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
                  + "WHERE eq.id = ? FOR UPDATE OF eq")) {
                ps.setInt(1, equipoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ReglaNegocioException("El equipo seleccionado no existe.");
                    String estado = rs.getString(2);
                    if (!"OPERATIVO".equals(rs.getString(1)))
                        throw new ReglaNegocioException(
                                "Solo se pueden asignar equipos operativos (estado actual: " + estado + ").");
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM empleados WHERE id = ? AND activo = TRUE")) {
                ps.setInt(1, empleadoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new ReglaNegocioException("El empleado seleccionado no existe o está inactivo.");
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones WHERE equipo_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, equipoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) throw new ReglaNegocioException("Ese equipo ya tiene una asignación vigente.");
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO asignaciones (equipo_id, empleado_id, fecha_inicio, observaciones) VALUES (?,?,?,?)")) {
                ps.setInt(1, equipoId);
                ps.setInt(2, empleadoId);
                ps.setDate(3, Date.valueOf(inicio));
                ps.setString(4, observaciones);
                ps.executeUpdate();
            }
        });
    }

    /** Cierra la asignación hoy (o en su fecha de inicio si esta es futura). */
    public void finalizar(int asignacionId) throws SQLException {
        final String sql = "UPDATE asignaciones SET fecha_fin = GREATEST(CURDATE(), fecha_inicio) "
                         + "WHERE id = ? AND fecha_fin IS NULL";
        DataBaseConnection.ejecutarSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setInt(1, asignacionId);
                if (ps.executeUpdate() == 0) {
                    throw new ReglaNegocioException("La asignación ya estaba finalizada.");
                }
            }
        });
    }

    // ---------- editar y eliminar ----------

    /** Una asignacion finalizada que duro esto o menos se considera un registro por error y puede eliminarse. */
    private static final int DIAS_MAX_ELIMINAR_FINALIZADA = 7;

    private record FilaAsignacion(int empleadoId, LocalDate inicio, LocalDate fin, boolean cerradaPorBaja) { }

    /**
     * Edita empleado, fechas y observaciones. El equipo no se cambia (si fue el equipo equivocado,
     * se elimina la asignacion y se crea otra). 'original' es lo que el usuario tenia en pantalla:
     * si otro usuario la cambio mientras tanto, no se guarda nada.
     */
    public void editar(Asignacion original, int empleadoId, LocalDate inicio, LocalDate fin,
                       String observaciones) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            FilaAsignacion f = bloquear(cn, original);
            LocalDate hoy = hoyDelServidor(cn);

            if (empleadoId != f.empleadoId()) {
                if (f.fin() != null)
                    throw new ReglaNegocioException("En una asignación finalizada no se puede cambiar el empleado: "
                            + "es historial. Si fue un error, elimínala (solo se puede eliminar la más reciente del equipo).");
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT 1 FROM empleados WHERE id = ? AND activo = TRUE")) {
                    ps.setInt(1, empleadoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next())
                            throw new ReglaNegocioException("El empleado seleccionado no existe o está inactivo.");
                    }
                }
            }

            boolean cambioFechas = !inicio.equals(f.inicio()) || !Objects.equals(fin, f.fin());
            if (cambioFechas) {
                if (f.cerradaPorBaja())
                    throw new ReglaNegocioException("Esta asignación se cerró por la baja del equipo; "
                            + "solo puedes editar sus observaciones.");
                if (f.fin() == null && fin != null)
                    throw new ReglaNegocioException("Para cerrar una asignación vigente usa \"Finalizar asignación\".");
                if (f.fin() != null && fin == null)
                    throw new ReglaNegocioException("Una asignación finalizada no se puede reabrir. Crea una nueva.");
                if (!inicio.equals(f.inicio()) && inicio.isAfter(hoy))
                    throw new ReglaNegocioException("La fecha de inicio no puede ser futura.");
                if (fin != null) {
                    if (fin.isBefore(inicio))
                        throw new ReglaNegocioException("La fecha de fin no puede ser anterior a la de inicio.");
                    if (!fin.equals(f.fin()) && fin.isAfter(hoy))
                        throw new ReglaNegocioException("La fecha de fin no puede ser futura.");
                }
                // Dos asignaciones del mismo equipo no pueden cruzarse (entregar y recibir el mismo dia si se permite)
                LocalDate finEfectivo = (fin == null) ? LocalDate.of(9999, 12, 31) : fin;
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT 1 FROM asignaciones WHERE equipo_id = ? AND id <> ? "
                      + "AND fecha_inicio < ? AND ? < COALESCE(fecha_fin, '9999-12-31') LIMIT 1")) {
                    ps.setInt(1, original.equipoId());
                    ps.setInt(2, original.id());
                    ps.setDate(3, Date.valueOf(finEfectivo));
                    ps.setDate(4, Date.valueOf(inicio));
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next())
                            throw new ReglaNegocioException(
                                    "Las fechas se cruzan con otra asignación de este mismo equipo.");
                    }
                }
            }

            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones SET empleado_id = ?, fecha_inicio = ?, fecha_fin = ?, observaciones = ? "
                  + "WHERE id = ?")) {
                ps.setInt(1, empleadoId);
                ps.setDate(2, Date.valueOf(inicio));
                ps.setDate(3, fin == null ? null : Date.valueOf(fin));
                ps.setString(4, observaciones);
                ps.setInt(5, original.id());
                ps.executeUpdate();
            }
        });
    }

    /**
     * Elimina una asignacion registrada por error. Solo se permite si:
     *  - el equipo no fue eliminado y la asignacion no se cerro por la baja del equipo;
     *  - es la mas reciente de ese equipo (las anteriores son historial);
     *  - esta vigente, o ya finalizada pero duro pocos dias (se entrego y se deshizo).
     */
    public void eliminar(Asignacion original) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            FilaAsignacion f = bloquear(cn, original);
            if (f.cerradaPorBaja())
                throw new ReglaNegocioException("Esta asignación se cerró por la baja del equipo y no se puede eliminar.");

            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones WHERE equipo_id = ? AND id <> ? "
                  + "AND (fecha_inicio > ? OR (fecha_inicio = ? AND id > ?)) LIMIT 1")) {
                ps.setInt(1, original.equipoId());
                ps.setInt(2, original.id());
                ps.setDate(3, Date.valueOf(f.inicio()));
                ps.setDate(4, Date.valueOf(f.inicio()));
                ps.setInt(5, original.id());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next())
                        throw new ReglaNegocioException("Solo se puede eliminar la asignación más reciente del equipo. "
                                + "Las anteriores forman parte del historial.");
                }
            }
            if (f.fin() != null
                    && java.time.temporal.ChronoUnit.DAYS.between(f.inicio(), f.fin()) > DIAS_MAX_ELIMINAR_FINALIZADA)
                throw new ReglaNegocioException("Esta asignación duró más de " + DIAS_MAX_ELIMINAR_FINALIZADA
                        + " días: es historial real, no un error, y no se puede eliminar.");

            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM asignaciones WHERE id = ?")) {
                ps.setInt(1, original.id());
                ps.executeUpdate();
            }
        });
    }

    /**
     * Bloquea el equipo y luego la asignacion (mismo orden que insertar() y darDeBaja(), para evitar
     * bloqueos cruzados) y verifica que siga igual a lo que el usuario tenia en pantalla.
     */
    private FilaAsignacion bloquear(Connection cn, Asignacion original) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT eliminado FROM equipos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, original.equipoId());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean(1))
                    throw new ReglaNegocioException(
                            "El equipo de esta asignación fue eliminado; su historial ya no se puede modificar.");
            }
        }
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT empleado_id, fecha_inicio, fecha_fin, cerrada_por_baja, observaciones "
              + "FROM asignaciones WHERE id = ? AND equipo_id = ? FOR UPDATE")) {
            ps.setInt(1, original.id());
            ps.setInt(2, original.equipoId());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next())
                    throw new ReglaNegocioException("La asignación ya no existe (otro usuario pudo eliminarla). "
                            + "Actualiza la lista.");
                Date fin = rs.getDate("fecha_fin");
                FilaAsignacion f = new FilaAsignacion(rs.getInt("empleado_id"),
                        rs.getDate("fecha_inicio").toLocalDate(),
                        fin == null ? null : fin.toLocalDate(),
                        rs.getBoolean("cerrada_por_baja"));
                if (f.empleadoId() != original.empleadoId()
                        || !f.inicio().equals(original.fechaInicio())
                        || !Objects.equals(f.fin(), original.fechaFin())
                        || !Objects.equals(vacioANull(rs.getString("observaciones")), vacioANull(original.observaciones())))
                    throw new ReglaNegocioException("Otro usuario modificó esta asignación mientras la tenías abierta. "
                            + "Actualiza la lista y vuelve a intentarlo.");
                return f;
            }
        }
    }

    private static String vacioANull(String t) {
        return (t == null || t.isBlank()) ? null : t.trim();
    }

    /** Fecha de hoy segun el servidor MySQL: la misma que usa finalizar() (CURDATE()). */
    private LocalDate hoyDelServidor(Connection cn) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT CURDATE()");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getDate(1).toLocalDate();
        }
    }

    // ---------- auxiliares ----------

    /** Solo se llama con SQL fijo escrito en esta clase, nunca con texto del usuario. */
    private List<Catalogo> catalogo(String sql) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(new Catalogo(rs.getInt("id"), rs.getString("nombre")));
            }
            return lista;
        });
    }

    private Asignacion mapear(ResultSet rs) throws SQLException {
        Date fin = rs.getDate("fecha_fin");
        return new Asignacion(
                rs.getInt("id"),
                rs.getInt("equipo_id"), rs.getString("codigo_inventario"), rs.getString("equipo"),
                rs.getInt("empleado_id"), rs.getString("empleado"), rs.getString("departamento"),
                rs.getDate("fecha_inicio").toLocalDate(),
                fin == null ? null : fin.toLocalDate(),
                rs.getString("observaciones"));
    }
}