package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.sql.Types;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Mantenimiento;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class MantenimientoRepository {

    private static final String SELECT_BASE =
      "SELECT mt.id, mt.equipo_id, eq.codigo_inventario, CONCAT(m.nombre, ' ', eq.modelo) AS equipo, "
    + "       mt.fecha, mt.tipo, mt.descripcion, "
    + "       COALESCE(CONCAT(re.nombres, ' ', re.apellidos), mt.realizado_por_libre) AS realizado_por "
    + "FROM mantenimientos mt "
    + "JOIN equipos eq ON eq.id = mt.equipo_id "
    + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
    + "JOIN marcas m ON m.id = eq.marca_id "
    + "LEFT JOIN empleados re ON re.id = mt.realizado_por_empleado_id ";

    // ---------- Consultas ----------

    /** tipo: "Preventivo" / "Correctivo" o null = todos. */
    public List<Mantenimiento> listar(String texto, String tipo) throws SQLException {
    // Mantenimientos solo aplica a computadoras (Laptop/Desktop)
    StringBuilder sql = new StringBuilder(SELECT_BASE)
            .append("WHERE te.nombre IN ").append(TiposEquipo.SQL_IN).append(" ");
    List<Object> params = new ArrayList<>();

    if (texto != null && !texto.isBlank()) {
        sql.append("AND (eq.codigo_inventario LIKE ? OR eq.modelo LIKE ? OR m.nombre LIKE ? "
                 + "OR mt.descripcion LIKE ? "
                 + "OR COALESCE(CONCAT(re.nombres, ' ', re.apellidos), mt.realizado_por_libre) LIKE ?) ");
        String like = SqlUtil.like(texto);
        for (int i = 0; i < 5; i++) params.add(like);
    }
    if (tipo != null) {
        sql.append("AND mt.tipo = ? ");
        params.add(tipo);
    }
    sql.append("ORDER BY mt.fecha DESC, mt.id DESC");
    final String consulta = sql.toString();

    return DataBaseConnection.ejecutar(cn -> {
        List<Mantenimiento> lista = new ArrayList<>();
        try (PreparedStatement ps = cn.prepareStatement(consulta)) {
            for (int i = 0; i < params.size(); i++) ps.setObject(i + 1, params.get(i));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(mapear(rs));
            }
        }
        return lista;
     });
    }

    /** Equipos que no están dados de baja. */
    public List<Catalogo> equiposMantenibles() throws SQLException {
        return catalogo("SELECT eq.id, CONCAT(eq.codigo_inventario, ' · ', m.nombre, ' ', eq.modelo) AS nombre "
                      + "FROM equipos eq "
                      + "JOIN marcas m ON m.id = eq.marca_id "
                      + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
                      + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
                      + "WHERE efu.codigo <> 'BAJA' AND te.nombre IN " + TiposEquipo.SQL_IN + " "
                      + "ORDER BY eq.codigo_inventario");
    }

    /**
     * Sugerencias para "Realizado por": solo empleados activos que tienen cuenta de usuario.
     * Los empleados sin usuario y los nombres escritos a mano (personas ajenas a la empresa)
     * no se ofrecen como sugerencia; lo escrito a mano queda únicamente en el registro
     * del mantenimiento.
     */
    public List<String> sugerenciasRealizadoPor() throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            List<String> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT DISTINCT CONCAT(e.nombres, ' ', e.apellidos) AS nombre "
                  + "FROM empleados e "
                  + "JOIN usuarios u ON u.empleado_id = e.id "
                  + "WHERE e.activo = TRUE ORDER BY nombre");
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) lista.add(rs.getString(1));
            }
            return lista;
        });
    }

    /** Estados que se pueden aplicar desde un mantenimiento (la baja se hace desde Equipos). */
    public List<Catalogo> estadosFuncionales() throws SQLException {
        return catalogo("SELECT id, nombre FROM estados_funcionales WHERE codigo <> 'BAJA' ORDER BY id");
    }

    /** Nombre del empleado del usuario logueado (para preseleccionar), o null si no se encuentra. */
    public String nombreEmpleadoDe(String username) throws SQLException {
        if (username == null) return null;
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT CONCAT(e.nombres, ' ', e.apellidos) FROM usuarios u "
                  + "JOIN empleados e ON e.id = u.empleado_id WHERE u.username = ?")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getString(1) : null;
                }
            }
        });
    }

    // ---------- Escritura (mantenimiento + cambio de estado opcional, todo o nada) ----------

    /** estadoPostId: 0 = no cambiar el estado del equipo. */
    public void insertar(Mantenimiento m, int estadoPostId) throws SQLException {
    DataBaseConnection.transaccionSinResultado(cn -> {
        exigirNoBaja(cn, m.equipoId());
        Integer empId = empleadoIdPorNombre(cn, m.realizadoPor());
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO mantenimientos (equipo_id, fecha, tipo, descripcion, "
              + "realizado_por_empleado_id, realizado_por_libre) VALUES (?,?,?,?,?,?)")) {
            ps.setInt(1, m.equipoId());
            ps.setDate(2, Date.valueOf(m.fecha()));
            ps.setString(3, m.tipo());
            ps.setString(4, m.descripcion());
            ps.setObject(5, empId, Types.INTEGER);
            ps.setString(6, empId == null ? m.realizadoPor() : null);
            ps.executeUpdate();
        }
        cambiarEstado(cn, m.equipoId(), estadoPostId);
    });
    }

    /** El equipo no se puede cambiar al editar: solo fecha, tipo, descripción y responsable. */
public void actualizar(Mantenimiento m, int estadoPostId) throws SQLException {
    DataBaseConnection.transaccionSinResultado(cn -> {
        // 1) El equipo se toma de la BD, no de lo que mande la pantalla
        int equipoId;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT equipo_id FROM mantenimientos WHERE id = ?")) {
            ps.setInt(1, m.id());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next())
                    throw new ReglaNegocioException(
                            "El mantenimiento ya no existe (otro usuario pudo eliminarlo). Actualiza la lista.");
                equipoId = rs.getInt(1);
            }
        }
        // 2) Se bloquea el equipo (mismo orden que insertar) y se rechaza si fue eliminado
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT eliminado FROM equipos WHERE id = ? FOR UPDATE")) {
            ps.setInt(1, equipoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean(1))
                    throw new ReglaNegocioException(
                            "El equipo de este mantenimiento fue eliminado; su historial ya no se puede modificar.");
            }
        }
        // 3) Actualizar
        Integer empId = empleadoIdPorNombre(cn, m.realizadoPor());
        try (PreparedStatement ps = cn.prepareStatement(
                "UPDATE mantenimientos SET fecha=?, tipo=?, descripcion=?, "
              + "realizado_por_empleado_id=?, realizado_por_libre=? WHERE id=?")) {
            ps.setDate(1, Date.valueOf(m.fecha()));
            ps.setString(2, m.tipo());
            ps.setString(3, m.descripcion());
            ps.setObject(4, empId, Types.INTEGER);
            ps.setString(5, empId == null ? m.realizadoPor() : null);
            ps.setInt(6, m.id());
            if (ps.executeUpdate() == 0)
                throw new ReglaNegocioException(
                        "El mantenimiento ya no existe (otro usuario pudo eliminarlo). Actualiza la lista.");
        }
        cambiarEstado(cn, equipoId, estadoPostId);
      });
    }

    /** Borrado físico: es un registro de historial sin dependientes. true si se borró. */
    public boolean eliminar(int mantenimientoId) throws SQLException {
        final boolean[] borrado = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM mantenimientos WHERE id = ?")) {
                ps.setInt(1, mantenimientoId);
                borrado[0] = ps.executeUpdate() > 0;
            }
        });
        return borrado[0];
    }

    // ---------- Auxiliares ----------
    /**
     * id del empleado solo si el texto coincide con exactamente un empleado que tiene cuenta
     * de usuario. Cualquier otro nombre (empleados sin usuario, personas ajenas) = null,
     * y se guarda como texto libre.
     */
    private Integer empleadoIdPorNombre(Connection cn, String nombre) throws SQLException {
    try (PreparedStatement ps = cn.prepareStatement(
            "SELECT DISTINCT e.id FROM empleados e "
          + "JOIN usuarios u ON u.empleado_id = e.id "
          + "WHERE CONCAT(e.nombres, ' ', e.apellidos) = ? LIMIT 2")) {
        ps.setString(1, nombre);
        try (ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            int id = rs.getInt(1);
            return rs.next() ? null : id;   // dos usuarios con el mismo nombre: se guarda como texto
        }
     }
   }
    
    /** Bloquea el equipo y rechaza el registro si no existe, fue eliminado, no es computadora o está de baja. */
    private void exigirNoBaja(Connection cn, int equipoId) throws SQLException {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT efu.codigo, eq.eliminado, te.nombre FROM equipos eq "
              + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
              + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
              + "WHERE eq.id = ? FOR UPDATE OF eq")) {
            ps.setInt(1, equipoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("El equipo seleccionado no existe.");
                if (rs.getBoolean(2))
                    throw new ReglaNegocioException("El equipo fue eliminado: no se pueden registrar mantenimientos.");
                if (!TiposEquipo.requiereComputo(rs.getString(3)))
                    throw new ReglaNegocioException("Los mantenimientos solo aplican a computadoras (Laptop o Desktop).");
                if ("BAJA".equals(rs.getString(1)))
                    throw new ReglaNegocioException("El equipo está dado de baja: no se pueden registrar mantenimientos.");
            }
        }
    }

    /** Nunca "revive" un equipo de baja, ni permite dar de baja desde un mantenimiento. */
    private void cambiarEstado(Connection cn, int equipoId, int estadoPostId) throws SQLException {
        if (estadoPostId <= 0) return;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT codigo FROM estados_funcionales WHERE id = ?")) {
            ps.setInt(1, estadoPostId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new ReglaNegocioException("El estado seleccionado no existe.");
                if ("BAJA".equals(rs.getString(1)))
                    throw new ReglaNegocioException(
                            "La baja se hace desde Computadoras con \"Dar de baja\", no desde un mantenimiento.");
            }
        }
        try (PreparedStatement ps = cn.prepareStatement(
                "UPDATE equipos SET estado_funcional_id = ? WHERE id = ? "
              + "AND estado_funcional_id <> (SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
            ps.setInt(1, estadoPostId);
            ps.setInt(2, equipoId);
            ps.executeUpdate();
        }
    }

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

    private Mantenimiento mapear(ResultSet rs) throws SQLException {
        return new Mantenimiento(
                rs.getInt("id"),
                rs.getInt("equipo_id"), rs.getString("codigo_inventario"), rs.getString("equipo"),
                rs.getDate("fecha").toLocalDate(),
                rs.getString("tipo"),
                rs.getString("descripcion"),
                rs.getString("realizado_por"));
    }
}