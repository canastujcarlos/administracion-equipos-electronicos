 package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Empleado;
import main.java.com.aliprinsa.administracion.gusto.model.Usuario;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

public class UsuarioRepository {

    private static final String SELECT_BASE =
          "SELECT u.id, u.username, u.rol_id, r.nombre AS rol, u.empleado_id, "
        + "       e.nombres, e.apellidos, e.departamento_id, d.nombre AS departamento, u.activo "
        + "FROM usuarios u "
        + "JOIN roles r ON r.id = u.rol_id "
        + "LEFT JOIN empleados e ON e.id = u.empleado_id "
        + "LEFT JOIN departamentos d ON d.id = e.departamento_id ";

    // ---------- Consultas ----------

    /** texto y rolId son filtros opcionales (null o 0 = sin filtro). */
    public List<Usuario> listar(String texto, Integer rolId) throws SQLException {
        StringBuilder sql = new StringBuilder(SELECT_BASE).append("WHERE 1=1 ");
        List<Object> params = new ArrayList<>();

        if (texto != null && !texto.isBlank()) {
            sql.append("AND (u.username LIKE ? OR CONCAT(e.nombres, ' ', e.apellidos) LIKE ? "
                     + "OR d.nombre LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 3; i++) params.add(like);
        }
        if (rolId != null && rolId > 0) {
            sql.append("AND u.rol_id = ? ");
            params.add(rolId);
        }
        sql.append("ORDER BY u.activo DESC, e.nombres, e.apellidos");
        final String consulta = sql.toString();

        return DataBaseConnection.ejecutar(cn -> {
            List<Usuario> lista = new ArrayList<>();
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
        Set<String> permitidas = Set.of("roles", "departamentos");   // lista blanca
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

    public int rolIdDe(String nombre) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("SELECT id FROM roles WHERE nombre = ?")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt(1) : 0;
                }
            }
        });
    }

    /** true si el correo ya existe como empleado o como username. */
    public boolean existeCorreo(String correo) throws SQLException {
        final String sql = "SELECT 1 FROM empleados WHERE correo = ? UNION SELECT 1 FROM usuarios WHERE username = ?";
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setString(1, correo);
                ps.setString(2, correo);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

     /** Empleados activos que todavía no tienen cuenta. */
    public List<Empleado> empleadosSinCuenta() throws SQLException {
    final String sql = "SELECT e.id, e.nombres, e.apellidos, e.correo, e.departamento_id "
                     + "FROM empleados e "
                     + "WHERE e.activo = TRUE AND NOT EXISTS (SELECT 1 FROM usuarios u WHERE u.empleado_id = e.id) "
                     + "ORDER BY e.nombres, e.apellidos";
    return DataBaseConnection.ejecutar(cn -> {
        List<Empleado> lista = new ArrayList<>();
        try (PreparedStatement ps = cn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) lista.add(new Empleado(rs.getInt("id"), rs.getString("nombres"),
                    rs.getString("apellidos"), rs.getString("correo"), rs.getInt("departamento_id")));
        }
        return lista;
    });
    }

    /** Igual que existeCorreo(correo), pero ignora al empleado que se está vinculando. */
    public boolean existeCorreo(String correo, Integer excluirEmpleadoId) throws SQLException {
    if (excluirEmpleadoId == null) return existeCorreo(correo);
    final String sql = "SELECT 1 FROM empleados WHERE correo = ? AND id <> ? "
                     + "UNION SELECT 1 FROM usuarios WHERE username = ?";
    return DataBaseConnection.ejecutar(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setString(1, correo);
            ps.setInt(2, excluirEmpleadoId);
            ps.setString(3, correo);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    });
   } 

  /** true si ya existe un empleado con ese nombre (sin distinguir mayúsculas ni tildes). */
  public boolean existeEmpleado(String nombres, String apellidos) throws SQLException {
    return DataBaseConnection.ejecutar(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT 1 FROM empleados WHERE nombres = ? AND apellidos = ?")) {
            ps.setString(1, nombres);
            ps.setString(2, apellidos);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
     });
    }
  
    // ---------- Escritura ----------

    /** Si u.empleadoId() es null crea empleado + cuenta; si trae id, vincula la cuenta a ese empleado. */
public void crear(Usuario u, String hash) throws SQLException {
    DataBaseConnection.transaccionSinResultado(cn -> {
        int empleadoId;
        if (u.empleadoId() == null) {
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO empleados (nombres, apellidos, correo, departamento_id) VALUES (?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, u.nombres());
                ps.setString(2, u.apellidos());
                ps.setString(3, u.username());
                ps.setInt(4, u.departamentoId());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id del empleado creado.");
                    empleadoId = keys.getInt(1);
                }
            }
        } else {
            empleadoId = u.empleadoId();
            String correoActual;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT correo FROM empleados WHERE id = ? FOR UPDATE")) {
                ps.setInt(1, empleadoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next())
                        throw new ReglaNegocioException("El empleado ya no existe. Actualiza la lista.");
                    correoActual = rs.getString(1);
                }
            }
            try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM usuarios WHERE empleado_id = ?")) {
                ps.setInt(1, empleadoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) throw new ReglaNegocioException("Ese empleado ya tiene una cuenta.");
                }
            }
            if (correoActual == null) {
                try (PreparedStatement ps = cn.prepareStatement("UPDATE empleados SET correo = ? WHERE id = ?")) {
                    ps.setString(1, u.username());
                    ps.setInt(2, empleadoId);
                    ps.executeUpdate();
                }
            } else if (!correoActual.equalsIgnoreCase(u.username())) {
                throw new ReglaNegocioException("Ese empleado ya tiene el correo " + correoActual
                        + "; la cuenta debe usar ese mismo correo.");
            }
        }
        try (PreparedStatement ps = cn.prepareStatement(
                "INSERT INTO usuarios (username, contrasena_hash, rol_id, empleado_id, activo) "
              + "VALUES (?,?,?,?,TRUE)")) {
            ps.setString(1, u.username());
            ps.setString(2, hash);
            ps.setInt(3, u.rolId());
            ps.setInt(4, empleadoId);
            ps.executeUpdate();
        }
     });
   }

    /** Actualiza rol y estado del usuario, y nombres/departamento de su empleado. */
    public void actualizar(Usuario u) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE usuarios SET rol_id = ?, activo = ? WHERE id = ?")) {
                ps.setInt(1, u.rolId());
                ps.setBoolean(2, u.activo());
                ps.setInt(3, u.id());
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException(
                            "El usuario ya no existe (otro administrador pudo eliminarlo). Actualiza la lista.");
            }
            if (u.empleadoId() != null) {
                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE empleados SET nombres = ?, apellidos = ?, departamento_id = ? WHERE id = ?")) {
                    ps.setString(1, u.nombres());
                    ps.setString(2, u.apellidos());
                    ps.setInt(3, u.departamentoId());
                    ps.setInt(4, u.empleadoId());
                    ps.executeUpdate();
                }
            }
        });
    }

    public void cambiarPassword(int usuarioId, String hash) throws SQLException {
        DataBaseConnection.ejecutarSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE usuarios SET contrasena_hash = ?, intentos_fallidos = 0, bloqueado_hasta = NULL "
                  + "WHERE id = ?")) {
                ps.setString(1, hash);
                ps.setInt(2, usuarioId);
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException(
                            "El usuario ya no existe (otro administrador pudo eliminarlo). Actualiza la lista.");
            }
        });
    }

    // ---------- Auxiliares ----------

    private Usuario mapear(ResultSet rs) throws SQLException {
        int emp = rs.getInt("empleado_id");
        Integer empleadoId = rs.wasNull() ? null : emp;
        return new Usuario(
                rs.getInt("id"),
                rs.getString("username"),
                rs.getInt("rol_id"), rs.getString("rol"),
                empleadoId,
                rs.getString("nombres"), rs.getString("apellidos"),
                rs.getInt("departamento_id"), rs.getString("departamento"),
                rs.getBoolean("activo"));
    }

    /** Elimina la cuenta. Devuelve true si también se eliminó el empleado (no tenía historial). */
    public boolean eliminar(int usuarioId, String usernameActual) throws SQLException {
        final boolean[] empleadoBorrado = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            Integer empleadoId;
            boolean esAdminActivo;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT u.username, u.empleado_id, (r.nombre = 'Administrador' AND u.activo = TRUE) "
                  + "FROM usuarios u JOIN roles r ON r.id = u.rol_id WHERE u.id = ? FOR UPDATE")) {
                ps.setInt(1, usuarioId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next())
                        throw new ReglaNegocioException("El usuario ya no existe (otro administrador pudo eliminarlo).");
                    if (rs.getString(1).equalsIgnoreCase(usernameActual))
                        throw new ReglaNegocioException("No puedes eliminar tu propia cuenta.");
                    int e = rs.getInt(2);
                    empleadoId = rs.wasNull() ? null : e;
                    esAdminActivo = rs.getBoolean(3);
                }
            }
            if (esAdminActivo) {
                try (PreparedStatement ps = cn.prepareStatement(
                        "SELECT COUNT(*) FROM usuarios u JOIN roles r ON r.id = u.rol_id "
                      + "WHERE r.nombre = 'Administrador' AND u.activo = TRUE AND u.id <> ? FOR UPDATE")) {
                    ps.setInt(1, usuarioId);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        if (rs.getInt(1) == 0)
                            throw new ReglaNegocioException("No se puede eliminar al único administrador activo.");
                    }
                }
            }
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM usuarios WHERE id = ?")) {
                ps.setInt(1, usuarioId);
                ps.executeUpdate();
            }
            if (empleadoId != null) {
                try (PreparedStatement ps = cn.prepareStatement(
                        "DELETE FROM empleados WHERE id = ? "
                      + "AND NOT EXISTS (SELECT 1 FROM asignaciones WHERE empleado_id = ?) "
                      + "AND NOT EXISTS (SELECT 1 FROM equipos WHERE levantado_por_id = ?) "
                      + "AND NOT EXISTS (SELECT 1 FROM asignaciones_telefono WHERE empleado_id = ?) "
                      + "AND NOT EXISTS (SELECT 1 FROM asignaciones_dispositivo WHERE empleado_id = ?) "
                      + "AND NOT EXISTS (SELECT 1 FROM mantenimientos WHERE realizado_por_empleado_id = ?)")) {
                    ps.setInt(1, empleadoId);
                    ps.setInt(2, empleadoId);
                    ps.setInt(3, empleadoId);
                    ps.setInt(4, empleadoId);
                    ps.setInt(5, empleadoId);
                    ps.setInt(6, empleadoId);
                    empleadoBorrado[0] = ps.executeUpdate() > 0;
                }
            }
        });
        return empleadoBorrado[0];
    }
}