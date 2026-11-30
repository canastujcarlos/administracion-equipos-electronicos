package main.java.com.aliprinsa.administracion.gusto.repository;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import main.java.com.aliprinsa.administracion.gusto.config.DataBaseConnection;
import main.java.com.aliprinsa.administracion.gusto.dto.request.LoginDTORequest;
import main.java.com.aliprinsa.administracion.gusto.dto.response.LoginDTOResponse;
import main.java.com.aliprinsa.administracion.gusto.model.Departamento;

/**
 * @author admin.practicas
 */
public class AuthRepository {

    /** Busca al usuario activo por correo (username). Devuelve null si no existe. */
    public LoginDTOResponse findUserbyEmail(LoginDTORequest req) throws SQLException {
        final String email = req.getEmail();
        final String sql = "SELECT e.nombres AS nombre, e.apellidos AS apellido, "
                         + "       u.contrasena_hash AS contrasena, r.nombre AS rol "
                         + "FROM usuarios u "
                         + "INNER JOIN empleados e ON u.empleado_id = e.id "
                         + "INNER JOIN roles r ON u.rol_id = r.id "
                         + "WHERE u.username = ? COLLATE utf8mb4_bin AND u.activo = TRUE";
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setString(1, email);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new LoginDTOResponse(
                                rs.getString("nombre"),
                                rs.getString("apellido"),
                                rs.getString("contrasena"),
                                rs.getString("rol"));
                    }
                }
            }
            return null;
        });
    }

    public List<Departamento> listarDepartamentos() throws SQLException {
        final String sql = "SELECT id, nombre FROM departamentos ORDER BY nombre";
        return DataBaseConnection.ejecutar(cn -> {
            List<Departamento> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new Departamento(rs.getInt("id"), rs.getString("nombre")));
                }
            }
            return lista;
        });
    }

    public boolean existeCorreo(String correo) throws SQLException {
        final String sql = "SELECT 1 FROM empleados WHERE correo = ?";
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setString(1, correo);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next();
                }
            }
        });
    }

    /** Las dos inserciones van juntas o no va ninguna. El correo funciona como username. */
    public void registrarEmpleadoYUsuario(String nombres, String apellidos, String correo,
                                          int departamentoId, String hash) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            int empleadoId;
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO empleados (nombres, apellidos, correo, departamento_id) VALUES (?,?,?,?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, nombres);
                ps.setString(2, apellidos);
                ps.setString(3, correo);
                ps.setInt(4, departamentoId);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id del empleado creado.");
                    empleadoId = keys.getInt(1);
                }
            }
            try (PreparedStatement ps = cn.prepareStatement(
                    "INSERT INTO usuarios (username, contrasena_hash, rol_id, empleado_id, activo) "
                  + "VALUES (?, ?, (SELECT id FROM roles WHERE nombre = 'Consultor'), ?, FALSE)")) {
                ps.setString(1, correo);
                ps.setString(2, hash);
                ps.setInt(3, empleadoId);
                ps.executeUpdate();
            }
        });
    }
    
    /** Rol actual del usuario activo; null si no existe o fue desactivado. */
    public String rolVigente(String username) throws SQLException {
    final String sql = "SELECT r.nombre FROM usuarios u "
                     + "JOIN roles r ON u.rol_id = r.id "
                     + "WHERE u.username = ? AND u.activo = TRUE";
    return DataBaseConnection.ejecutar(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    });
 }
    
    /** Segundos que le faltan a la cuenta para desbloquearse (0 = no está bloqueada). */
    public long segundosDeBloqueo(String username) throws SQLException {
    final String sql = "SELECT GREATEST(0, TIMESTAMPDIFF(SECOND, NOW(), bloqueado_hasta)) "
                     + "FROM usuarios WHERE username = ? AND bloqueado_hasta IS NOT NULL";
    return DataBaseConnection.ejecutar(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        }
    });
}

   /**
 * Suma un intento fallido y, al llegar al máximo, bloquea la cuenta. Si el bloqueo anterior
 * ya venció, la cuenta de intentos reinicia en 1. (MySQL evalúa los SET de izquierda a derecha:
 * el segundo ya ve el valor nuevo de intentos_fallidos.)
 */
    public void registrarFallo(String username, int maxIntentos, int minutosBloqueo) throws SQLException {
    final String sql =
          "UPDATE usuarios SET "
        + "intentos_fallidos = IF(bloqueado_hasta IS NOT NULL AND bloqueado_hasta <= NOW(), 1, intentos_fallidos + 1), "
        + "bloqueado_hasta = IF(intentos_fallidos >= ?, DATE_ADD(NOW(), INTERVAL ? MINUTE), "
        + "                     IF(bloqueado_hasta <= NOW(), NULL, bloqueado_hasta)) "
        + "WHERE username = ? AND activo = TRUE";
    DataBaseConnection.ejecutarSinResultado(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            ps.setInt(1, maxIntentos);
            ps.setInt(2, minutosBloqueo);
            ps.setString(3, username);
            ps.executeUpdate();
        }
    });
}

/** Login correcto: se borran los intentos fallidos. */
    public void limpiarIntentos(String username) throws SQLException {
    DataBaseConnection.ejecutarSinResultado(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(
                "UPDATE usuarios SET intentos_fallidos = 0, bloqueado_hasta = NULL "
              + "WHERE username = ? AND (intentos_fallidos <> 0 OR bloqueado_hasta IS NOT NULL)")) {
            ps.setString(1, username);
            ps.executeUpdate();
        }
    });
   }
    
    /** Intentos fallidos acumulados del usuario (0 si no existe o no tiene). */
public int intentosFallidos(String username) throws SQLException {
    return DataBaseConnection.ejecutar(cn -> {
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT intentos_fallidos FROM usuarios WHERE username = ?")) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    });
}
  }