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
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Acceso a datos de Teléfonos. Solo toca telefonos y asignaciones_telefono (y LEE marcas/empleados),
 * por lo que no puede afectar a Equipos ni a Asignaciones de equipos.
 */
public class TelefonoRepository {

    private static final String SELECT_BASE =
          "SELECT t.id, t.imei, t.marca_id, m.nombre AS marca, t.numero, t.capacidad_gb, "
        + "       asg.id AS asignacion_id, asg.empleado_id, "
        + "       CONCAT(emp.nombres, ' ', emp.apellidos) AS empleado, asg.fecha_inicio "
        + "FROM telefonos t "
        + "JOIN marcas m ON m.id = t.marca_id "
        + "LEFT JOIN asignaciones_telefono asg ON asg.telefono_id = t.id AND asg.fecha_fin IS NULL "
        + "LEFT JOIN empleados emp ON emp.id = asg.empleado_id "
        + "WHERE t.eliminado = 0 ";

    /** asignado: true = con responsable, false = disponibles, null = todos. */
    public List<Telefono> listar(String texto, Boolean asignado) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_BASE);
        List<Object> params = new ArrayList<>();
        if (texto != null && !texto.isBlank()) {
            sql.append("AND (t.imei LIKE ? OR t.numero LIKE ? OR m.nombre LIKE ? "
                     + "OR CONCAT(emp.nombres, ' ', emp.apellidos) LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 4; i++) params.add(like);
        }
        if (asignado != null) sql.append(asignado ? "AND asg.id IS NOT NULL " : "AND asg.id IS NULL ");
        sql.append("ORDER BY m.nombre, t.imei");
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

    // ---------- catálogos (solo lectura/alta de marcas; empleados los lee) ----------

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

    public void insertar(String imei, int marcaId, String numero, int capacidadGb) throws SQLException {
    try {
        DataBaseConnection.transaccionSinResultado(cn -> {
            exigirMarca(cn, marcaId);
            int estadoId = estadoInicial(cn);
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO telefonos (imei, marca_id, numero, capacidad_gb, estado_funcional_id) "
                  + "VALUES (?,?,?,?,?)")) {
                ps.setString(1, imei);
                ps.setInt(2, marcaId);
                ps.setString(3, numero);               // puede ser null
                ps.setInt(4, capacidadGb);
                ps.setInt(5, estadoId);
                ps.executeUpdate();
            }
        });
    } catch (SQLException e) {
        traducir(e);
    }
}
    //estado con el que nace un nuevo dispositivo
    private static int estadoInicial(Connection cn) throws SQLException {
    try (PreparedStatement ps = cn.prepareStatement(
            "SELECT id FROM estados_funcionales WHERE nombre = 'Operativo'");
         ResultSet rs = ps.executeQuery()) {
        if (!rs.next()) throw new ReglaNegocioException(
                "No existe el estado «Operativo» en el catálogo. Contacta a Sistemas.");
        return rs.getInt(1);
    }
}

    /** 'original' es lo que el usuario veía; si otro usuario lo cambió mientras tanto, no se guarda. */
    public void editar(Telefono original, String imei, int marcaId, String numero, int capacidadGb) throws SQLException {
        try {
            DataBaseConnection.transaccionSinResultado(cn -> {
                bloquearVigente(cn, original);
                exigirMarca(cn, marcaId);
                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE telefonos SET imei = ?, marca_id = ?, numero = ?, capacidad_gb = ? WHERE id = ?")) {
                    ps.setString(1, imei);
                    ps.setInt(2, marcaId);
                    ps.setString(3, numero);
                    ps.setInt(4, capacidadGb);
                    ps.setInt(5, original.id());
                    ps.executeUpdate();
                }
            });
        } catch (SQLException e) {
            traducir(e);
        }
    }

    /** Eliminación lógica. No se permite con responsable vigente: primero hay que finalizar la asignación. */
    public void eliminar(Telefono original, String motivo) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            bloquearVigente(cn, original);
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones_telefono WHERE telefono_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, original.id());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) throw new ReglaNegocioException(
                            "El teléfono tiene un responsable vigente. Finaliza la asignación antes de eliminarlo.");
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE telefonos SET eliminado = 1, motivo_eliminacion = ?, fecha_eliminacion = CURDATE() WHERE id = ?")) {
                ps.setString(1, motivo);
                ps.setInt(2, original.id());
                ps.executeUpdate();
            }
        });
    }

    // ---------- asignaciones ----------

    /**
     * Valida y asigna en una transacción. Se bloquea la fila del teléfono (FOR UPDATE) para que dos
     * usuarios no lo asignen a la vez; además la BD tiene un UNIQUE que lo impide como última barrera.
     */
    public void asignar(int telefonoId, int empleadoId, LocalDate inicio, String observaciones) throws SQLException {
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
                try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM empleados WHERE id = ? AND activo = TRUE")) {
                    ps.setInt(1, empleadoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new ReglaNegocioException("El empleado seleccionado no existe o está inactivo.");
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
                        "INSERT INTO asignaciones_telefono (telefono_id, empleado_id, fecha_inicio, observaciones) VALUES (?,?,?,?)")) {
                    ps.setInt(1, telefonoId);
                    ps.setInt(2, empleadoId);
                    ps.setDate(3, Date.valueOf(inicio));
                    ps.setString(4, observaciones);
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

    // ---------- auxiliares ----------

    private static Telefono mapear(ResultSet rs) throws SQLException {
        Date inicio = rs.getDate("fecha_inicio");
        int asg = rs.getInt("asignacion_id");
        boolean hayAsg = !rs.wasNull();
        int emp = rs.getInt("empleado_id");
        boolean hayEmp = !rs.wasNull();
        return new Telefono(rs.getInt("id"), rs.getString("imei"), rs.getInt("marca_id"), rs.getString("marca"),
                rs.getString("numero"), rs.getInt("capacidad_gb"),
                hayAsg ? asg : null, hayEmp ? emp : null, rs.getString("empleado"),
                inicio == null ? null : inicio.toLocalDate());
    }

    private static void exigirMarca(Connection cn, int marcaId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM marcas WHERE id = ?")) {
            ps.setInt(1, marcaId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("La marca seleccionada no existe.");
            }
        }
    }

    /** Bloquea el teléfono y verifica que no esté eliminado y siga igual a lo que el usuario veía. */
    private static void bloquearVigente(Connection cn, Telefono original) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT imei, marca_id, numero, capacidad_gb, eliminado FROM telefonos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, original.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean("eliminado"))
                    throw new ReglaNegocioException("El teléfono ya no existe (otro usuario pudo eliminarlo). Actualiza la lista.");
                if (!Objects.equals(rs.getString("imei"), original.imei())
                        || rs.getInt("marca_id") != original.marcaId()
                        || !Objects.equals(rs.getString("numero"), original.numero())
                        || rs.getInt("capacidad_gb") != original.capacidadGb())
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
        if (e.getErrorCode() == 1062 && m.contains("uq_un_vigente"))
            throw new ReglaNegocioException("Ese teléfono ya tiene una asignación vigente.");
        if (e.getErrorCode() == 3819)
            throw new ReglaNegocioException("Los datos del teléfono no cumplen las restricciones (IMEI de 15 dígitos y capacidad mayor que 0).");
        throw e;
    }
}