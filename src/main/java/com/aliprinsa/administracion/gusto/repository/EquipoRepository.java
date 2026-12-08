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
import main.java.com.aliprinsa.administracion.gusto.model.DatosComputo;
import main.java.com.aliprinsa.administracion.gusto.model.Equipo;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class EquipoRepository {

    private static final String SELECT_BASE =
          "SELECT eq.id, eq.codigo_inventario, eq.tipo_equipo_id, te.nombre AS tipo, "
        + "       eq.marca_id, m.nombre AS marca, eq.modelo, eq.numero_serie, eq.hostname, "
        + "       eq.mac_address, eq.ip_address, "
        + "       eq.ubicacion_id, ub.nombre AS ubicacion, s.nombre AS sede, "
        + "       eq.estado_fisico_id, ef.nombre AS estado_fisico, "
        + "       eq.estado_funcional_id, efu.nombre AS estado_funcional, eq.requiere_atencion, "
        + "       eq.fecha_levantamiento, "
        + "       eq.accesorios, eq.observaciones, "
        + "       CONCAT(emp.nombres, ' ', emp.apellidos) AS responsable, d.nombre AS departamento, "
        + "       CONCAT(lv.nombres, ' ', lv.apellidos) AS levantado_por, "
        + "       ec.equipo_id AS tiene_computo, ec.procesador, ec.ram_gb, ec.tipo_disco, "
        + "       ec.capacidad_disco_gb, ec.so_id, so.nombre AS so, ec.version_so, "
        + "       ec.dominio_grupo, ec.antivirus "
        + "FROM equipos eq "
        + "JOIN tipos_equipo te ON te.id = eq.tipo_equipo_id "
        + "JOIN marcas m ON m.id = eq.marca_id "
        + "LEFT JOIN ubicaciones ub ON ub.id = eq.ubicacion_id "
        + "LEFT JOIN sedes s ON s.id = ub.sede_id "
        + "JOIN estados_fisicos ef ON ef.id = eq.estado_fisico_id "
        + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
        + "JOIN empleados lv ON lv.id = eq.levantado_por_id "
        + "LEFT JOIN asignaciones a ON a.equipo_id = eq.id AND a.fecha_fin IS NULL "
        + "LEFT JOIN empleados emp ON emp.id = a.empleado_id "
        + "LEFT JOIN departamentos d ON d.id = emp.departamento_id "
        + "LEFT JOIN equipos_computo ec ON ec.equipo_id = eq.id "
        + "LEFT JOIN sistemas_operativos so ON so.id = ec.so_id ";

    private static final String SQL_INSERT =
      "INSERT INTO equipos (codigo_inventario, tipo_equipo_id, marca_id, modelo, numero_serie, "
    + "hostname, mac_address, ip_address, ubicacion_id, estado_fisico_id, estado_funcional_id, "
    + "requiere_atencion, fecha_levantamiento, accesorios, "
    + "observaciones, levantado_por_id) "
    + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,COALESCE(?, CURDATE()),?,?,?)";
    
    
    private static final String SQL_UPDATE =
      "UPDATE equipos SET codigo_inventario=?, tipo_equipo_id=?, marca_id=?, modelo=?, "
    + "numero_serie=?, hostname=?, mac_address=?, ip_address=?, ubicacion_id=?, "
    + "estado_fisico_id=?, estado_funcional_id=?, requiere_atencion=?, "
    + "fecha_levantamiento=COALESCE(?, fecha_levantamiento), "
    + "accesorios=?, observaciones=? WHERE id=?";

    // ---------- Consultas ----------

    /** texto, tipoId y estadoFuncionalId son filtros opcionales (null o 0 = sin filtro). */
    public List<Equipo> listar(String texto, Integer tipoId, Integer estadoFuncionalId) throws SQLException {
        // Solo computadoras (Laptop/Desktop): lo demas vive en Dispositivos
        StringBuilder sql = new StringBuilder(SELECT_BASE)
                .append("WHERE eq.eliminado = 0 AND te.nombre IN ").append(TiposEquipo.SQL_IN).append(" ");
        List<Object> params = new ArrayList<>();

        if (texto != null && !texto.isBlank()) {
            sql.append("AND (eq.codigo_inventario LIKE ? OR eq.modelo LIKE ? OR eq.numero_serie LIKE ? "
                     + "OR eq.hostname LIKE ? OR m.nombre LIKE ? OR eq.mac_address LIKE ? "
                     + "OR eq.ip_address LIKE ?) ");
            String like = SqlUtil.like(texto);
            for (int i = 0; i < 7; i++) params.add(like);
        }
        if (tipoId != null && tipoId > 0) {
            sql.append("AND eq.tipo_equipo_id = ? ");
            params.add(tipoId);
        }
        if (estadoFuncionalId != null && estadoFuncionalId > 0) {
            sql.append("AND eq.estado_funcional_id = ? ");
            params.add(estadoFuncionalId);
        }
        sql.append("ORDER BY eq.codigo_inventario");
        final String consulta = sql.toString();

        return DataBaseConnection.ejecutar(cn -> {
            List<Equipo> lista = new ArrayList<>();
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
        Set<String> permitidas = Set.of("tipos_equipo", "marcas", "ubicaciones", "sedes",
                                        "estados_fisicos", "estados_funcionales", "sistemas_operativos");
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

    /** Ubicaciones de una sede (sugerencias del combo). sedeId null = todas. */
    public List<Catalogo> ubicacionesPorSede(Integer sedeId) throws SQLException {
        final String sql = "SELECT id, nombre FROM ubicaciones "
                         + (sedeId == null ? "" : "WHERE sede_id = ? ") + "ORDER BY nombre";
        return DataBaseConnection.ejecutar(cn -> {
            List<Catalogo> lista = new ArrayList<>();
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                if (sedeId != null) ps.setInt(1, sedeId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) lista.add(new Catalogo(rs.getInt("id"), rs.getString("nombre")));
                }
            }
            return lista;
        });
    }
    
    //catalogo editables : marca,sede,ubicacion
    /** Devuelve la marca (sin distinguir mayúsculas, según el collation de la BD); si no existe, la crea. */
    public Catalogo obtenerOCrearMarca(String nombre) throws SQLException {
        final int[] id = {0};
        final String[] nombreReal = {nombre};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT id, nombre FROM marcas WHERE nombre = ? FOR UPDATE")) {
                ps.setString(1, nombre);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) { id[0] = rs.getInt(1); nombreReal[0] = rs.getString(2); return; }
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
        return new Catalogo(id[0], nombreReal[0]);
    }
    
     /** Cuenta TODAS las filas de equipos (incluidas las eliminadas lógicamente: siguen apuntando a la marca por FK). */
    public int contarEquiposPorMarca(int marcaId) throws SQLException {
        return contar("SELECT COUNT(*) FROM equipos WHERE marca_id = ?", marcaId);
    }

    public int contarEquiposPorSede(int sedeId) throws SQLException {
        return contar("SELECT COUNT(*) FROM equipos eq JOIN ubicaciones ub ON ub.id = eq.ubicacion_id "
                    + "WHERE ub.sede_id = ?", sedeId);
    }

    public int contarEquiposPorUbicacion(int ubicacionId) throws SQLException {
        return contar("SELECT COUNT(*) FROM equipos WHERE ubicacion_id = ?", ubicacionId);
    }

    public void eliminarMarca(int marcaId) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM marcas WHERE id = ?")) {
                ps.setInt(1, marcaId);
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException("La marca ya no existe (pudo eliminarla otro usuario).");
            }
        });
    }

    /** Borra la sede y sus ubicaciones. El service/controller ya bloquean si algún equipo las usa. */
    public void eliminarSede(int sedeId) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM ubicaciones WHERE sede_id = ?")) {
                ps.setInt(1, sedeId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM sedes WHERE id = ?")) {
                ps.setInt(1, sedeId);
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException("La sede ya no existe (pudo eliminarla otro usuario).");
            }
        });
    }

    /** Los equipos que la usaban quedan con ubicacion_id = NULL (solo se pierde la etiqueta). */
    public void eliminarUbicacion(int ubicacionId) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE equipos SET ubicacion_id = NULL WHERE ubicacion_id = ?")) {
                ps.setInt(1, ubicacionId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM ubicaciones WHERE id = ?")) {
                ps.setInt(1, ubicacionId);
                if (ps.executeUpdate() == 0)
                    throw new ReglaNegocioException("La ubicación ya no existe (pudo eliminarla otro usuario).");
            }
        });
    }

    private int contar(String sql, int id) throws SQLException {
        return DataBaseConnection.ejecutar(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(sql)) {
                ps.setInt(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    /** Duplicados de codigo_inventario, numero_serie o mac_address (excluye al propio equipo al editar). */
    public boolean existe(String campo, String valor, Integer excluirId) throws SQLException {
        Set<String> permitidos = Set.of("codigo_inventario", "numero_serie", "mac_address");
        if (!permitidos.contains(campo)) throw new IllegalArgumentException("Campo no permitido: " + campo);
        final String sql = "SELECT 1 FROM equipos WHERE " + campo + " = ? AND id <> ?";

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

    // ---------- Escritura ----------

    /** Inserta el equipo y, si trae datos de computo, su fila en equipos_computo. Todo o nada. */
    public void insertar(Equipo e, String usernameActual) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            validarEstadoFuncional(cn, null, e.estadoFuncionalId());   // un equipo nuevo no nace de baja
            int levantadoPor = empleadoIdDe(cn, usernameActual);
            Integer ubicacionId = resolverUbicacion(cn, e.sede(), e.ubicacion());
            int nuevoId;
            try (PreparedStatement ps = cn.prepareStatement(SQL_INSERT, Statement.RETURN_GENERATED_KEYS)) {
                int i = enlazarEquipo(ps, e, ubicacionId);
                ps.setInt(i, levantadoPor);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) throw new SQLException("No se obtuvo el id del equipo creado.");
                    nuevoId = keys.getInt(1);
                }
            }
            guardarComputo(cn, nuevoId, e.computo());
        });
    }

    /** Actualiza el equipo y sus datos de computo. Todo o nada. */
    public void actualizar(Equipo e) throws SQLException {
        DataBaseConnection.transaccionSinResultado(cn -> {
            validarEstadoFuncional(cn, e.id(), e.estadoFuncionalId());  // la baja/recuperacion solo por sus botones
            Integer ubicacionId = resolverUbicacion(cn, e.sede(), e.ubicacion());
            try (PreparedStatement ps = cn.prepareStatement(SQL_UPDATE)) {
                int i = enlazarEquipo(ps, e, ubicacionId);
                ps.setInt(i, e.id());
                ps.executeUpdate();
            }
            guardarComputo(cn, e.id(), e.computo());
        });
    }

    /** Baja logica: pasa al estado 'BAJA' y cierra su asignacion vigente. Todo o nada.
     *  Devuelve true si se aplico la baja; false si el equipo ya estaba dado de baja. */
    public boolean darDeBaja(int equipoId) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            int filas;
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE equipos SET estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA') "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id <> "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
                ps.setInt(1, equipoId);
                filas = ps.executeUpdate();
            }

            if (filas == 0) {
                // 0 filas: o el equipo no existe, o ya estaba de baja (o fue eliminado)
                try (PreparedStatement ps = cn.prepareStatement("SELECT 1 FROM equipos WHERE id = ?")) {
                    ps.setInt(1, equipoId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("No se encontró el equipo a dar de baja.");
                    }
                }
                return;
            }

            // GREATEST: si la asignacion empieza en fecha futura, fecha_fin nunca queda antes del inicio
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones SET fecha_fin = GREATEST(CURDATE(), fecha_inicio), cerrada_por_baja = 1 "
                  + "WHERE equipo_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, equipoId);
                ps.executeUpdate();
            }
            aplicada[0] = true;
        });
        return aplicada[0];
    }

    /** Recupera un equipo dado de baja, lo deja en el estado indicado y reabre la asignacion
     *  que cerro la baja. Devuelve true si se recupero; false si no existe, no estaba de baja
     *  o ya fue eliminado. */
    public boolean recuperar(int equipoId, int estadoFuncionalId) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE equipos SET estado_funcional_id = ? "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA') "
                  + "AND ? <> (SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {   // el destino nunca puede ser BAJA
                ps.setInt(1, estadoFuncionalId);
                ps.setInt(2, equipoId);
                ps.setInt(3, estadoFuncionalId);
                aplicada[0] = ps.executeUpdate() > 0;
            }
            if (!aplicada[0]) return;

            // Solo se reabre si el equipo no tiene ya una asignacion vigente
            boolean yaTieneVigente;
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT 1 FROM asignaciones WHERE equipo_id = ? AND fecha_fin IS NULL")) {
                ps.setInt(1, equipoId);
                try (ResultSet rs = ps.executeQuery()) {
                    yaTieneVigente = rs.next();
                }
            }
            if (!yaTieneVigente) {
                // Solo se reabre la ULTIMA asignacion cerrada por baja
                try (PreparedStatement ps = cn.prepareStatement(
                        "UPDATE asignaciones SET fecha_fin = NULL, cerrada_por_baja = 0 "
                      + "WHERE id = (SELECT id FROM (SELECT id FROM asignaciones "
                      + "WHERE equipo_id = ? AND cerrada_por_baja = 1 "
                      + "ORDER BY id DESC LIMIT 1) t)")) {
                    ps.setInt(1, equipoId);
                    ps.executeUpdate();
                }
            }
            // Se limpia cualquier marca que haya quedado sin usar
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE asignaciones SET cerrada_por_baja = 0 "
                  + "WHERE equipo_id = ? AND cerrada_por_baja = 1")) {
                ps.setInt(1, equipoId);
                ps.executeUpdate();
            }
        });
        return aplicada[0];
    }

    /** Eliminacion logica: solo si el equipo esta dado de baja y no fue eliminado antes. */
    public boolean eliminar(int equipoId, String motivo) throws SQLException {
        final boolean[] aplicada = {false};
        DataBaseConnection.transaccionSinResultado(cn -> {
            try (PreparedStatement ps = cn.prepareStatement(
                    "UPDATE equipos SET eliminado = 1, motivo_eliminacion = ?, fecha_eliminacion = CURDATE() "
                  + "WHERE id = ? AND eliminado = 0 AND estado_funcional_id = "
                  + "(SELECT id FROM estados_funcionales WHERE codigo = 'BAJA')")) {
                ps.setString(1, motivo);
                ps.setInt(2, equipoId);
                aplicada[0] = ps.executeUpdate() > 0;
            }
        });
        return aplicada[0];
    }

    // ---------- Auxiliares (reciben la conexion de la tarea en curso) ----------

    /**
     * Garantiza que la BAJA y la RECUPERACION solo ocurran por darDeBaja() y recuperar(), que son
     * las que cierran y reabren la asignacion. Al guardar el formulario:
     *  - un equipo nuevo no puede crearse dado de baja;
     *  - un equipo activo no puede pasar a baja;
     *  - un equipo de baja no puede salir de baja (puede editarse mientras siga en baja);
     *  - un equipo eliminado (o inexistente) no se puede editar.
     * Bloquea la fila del equipo (FOR UPDATE) para que otra PC no cambie su estado a la vez.
     * equipoId null = alta.
     */
    private void validarEstadoFuncional(Connection cn, Integer equipoId, int nuevoEstadoId) throws SQLException {
        boolean nuevoEsBaja;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT 1 FROM estados_funcionales WHERE id = ? AND codigo = 'BAJA'")) {
            ps.setInt(1, nuevoEstadoId);
            try (ResultSet rs = ps.executeQuery()) {
                nuevoEsBaja = rs.next();
            }
        }
        if (equipoId == null) {
            if (nuevoEsBaja)
                throw new ReglaNegocioException(
                        "Un equipo nuevo no puede registrarse dado de baja. Guárdalo y luego usa \"Dar de baja\".");
            return;
        }
        boolean actualEsBaja;
        try (PreparedStatement ps = cn.prepareStatement(
                "SELECT efu.codigo, eq.eliminado FROM equipos eq "
              + "JOIN estados_funcionales efu ON efu.id = eq.estado_funcional_id "
              + "WHERE eq.id = ? FOR UPDATE OF eq")) {
            ps.setInt(1, equipoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || rs.getBoolean(2))
                    throw new ReglaNegocioException("El equipo ya no existe o fue eliminado por otro usuario.");
                actualEsBaja = "BAJA".equals(rs.getString(1));
            }
        }
        if (nuevoEsBaja && !actualEsBaja)
            throw new ReglaNegocioException(
                    "Para dar de baja un equipo usa el botón \"Dar de baja\": así también se cierra su asignación.");
        if (!nuevoEsBaja && actualEsBaja)
            throw new ReglaNegocioException(
                    "El equipo está dado de baja. Usa el botón \"Recuperar\" para devolverlo a servicio.");
    }

    /** Parametros comunes de INSERT y UPDATE (17). Devuelve el siguiente indice libre. */
    private int enlazarEquipo(PreparedStatement ps, Equipo e, Integer ubicacionId) throws SQLException {
        int i = 1;
        ps.setString(i++, e.codigoInventario());
        ps.setInt(i++, e.tipoId());
        ps.setInt(i++, e.marcaId());
        ps.setString(i++, e.modelo());
        ps.setString(i++, e.numeroSerie());
        ps.setString(i++, e.hostname());
        ps.setString(i++, e.macAddress());
        ps.setString(i++, e.ipAddress());
        setIntNullable(ps, i++, ubicacionId);
        ps.setInt(i++, e.estadoFisicoId());
        ps.setInt(i++, e.estadoFuncionalId());
        ps.setBoolean(i++, e.requiereAtencion());
        setDateNullable(ps, i++, e.fechaLevantamiento());
        ps.setString(i++, e.accesorios());
        ps.setString(i++, e.observaciones());
        return i;
    }

    /**
     * Sede y ubicacion escritas a mano: devuelve el id de la ubicacion, creando la sede y/o la
     * ubicacion si no existen. Atomico (INSERT ... ON DUPLICATE KEY).
     * Requiere UNIQUE(nombre) en sedes y UNIQUE(sede_id, nombre) en ubicaciones.
     * El service garantiza que, si hay ubicacion, tambien hay sede.
     */
    private Integer resolverUbicacion(Connection cn, String sede, String ubicacion) throws SQLException {
        if (ubicacion == null) return null;
        if (sede == null) throw new IllegalArgumentException("Indica la sede de la ubicación.");

        int sedeId = upsertId(cn,
                "INSERT INTO sedes (nombre) VALUES (?) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)",
                sede, null);
        return upsertId(cn,
                "INSERT INTO ubicaciones (nombre, sede_id) VALUES (?, ?) ON DUPLICATE KEY UPDATE id = LAST_INSERT_ID(id)",
                ubicacion, sedeId);
    }

    /** Ejecuta el upsert y devuelve el id de la fila (nueva o existente) en la MISMA conexion. */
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

    /** Crea o actualiza la fila de equipos_computo. Si c es null (no es PC o quedo vacio) la elimina. */
    private void guardarComputo(Connection cn, int equipoId, DatosComputo c) throws SQLException {
        if (c == null) {
            try (PreparedStatement ps = cn.prepareStatement("DELETE FROM equipos_computo WHERE equipo_id = ?")) {
                ps.setInt(1, equipoId);
                ps.executeUpdate();
            }
            return;
        }
        String sql = "INSERT INTO equipos_computo (equipo_id, procesador, ram_gb, tipo_disco, "
                   + "capacidad_disco_gb, so_id, version_so, dominio_grupo, antivirus) "
                   + "VALUES (?,?,?,?,?,?,?,?,?) "
                   + "ON DUPLICATE KEY UPDATE procesador=VALUES(procesador), ram_gb=VALUES(ram_gb), "
                   + "tipo_disco=VALUES(tipo_disco), capacidad_disco_gb=VALUES(capacidad_disco_gb), "
                   + "so_id=VALUES(so_id), version_so=VALUES(version_so), "
                   + "dominio_grupo=VALUES(dominio_grupo), antivirus=VALUES(antivirus)";
        try (PreparedStatement ps = cn.prepareStatement(sql)) {
            int i = 1;
            ps.setInt(i++, equipoId);
            ps.setString(i++, c.procesador());
            setIntNullable(ps, i++, c.ramGb());
            ps.setString(i++, c.tipoDisco());
            setIntNullable(ps, i++, c.capacidadDiscoGb());
            setIntNullable(ps, i++, c.soId());
            ps.setString(i++, c.versionSo());
            ps.setString(i++, c.dominioGrupo());
            ps.setString(i, c.antivirus());
            ps.executeUpdate();
        }
    }

    /** empleado_id del usuario logueado. Si no se puede identificar, se rechaza: nunca se atribuye a otra persona. */
    private int empleadoIdDe(Connection cn, String username) throws SQLException {
        if (username != null) {
            try (PreparedStatement ps = cn.prepareStatement(
                    "SELECT empleado_id FROM usuarios WHERE username = ? AND empleado_id IS NOT NULL")) {
                ps.setString(1, username);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) return rs.getInt(1);
                }
            }
        }
        throw new ReglaNegocioException("No se pudo identificar a tu usuario. Cierra sesión e inicia de nuevo.");
    }

    private Equipo mapear(ResultSet rs) throws SQLException {
        DatosComputo computo = null;
        rs.getInt("tiene_computo");
        if (!rs.wasNull()) {
            computo = new DatosComputo(
                    rs.getString("procesador"),
                    intONull(rs, "ram_gb"),
                    rs.getString("tipo_disco"),
                    intONull(rs, "capacidad_disco_gb"),
                    intONull(rs, "so_id"), rs.getString("so"),
                    rs.getString("version_so"),
                    rs.getString("dominio_grupo"),
                    rs.getString("antivirus"));
        }
        return new Equipo(
                rs.getInt("id"),
                rs.getString("codigo_inventario"),
                rs.getInt("tipo_equipo_id"), rs.getString("tipo"),
                rs.getInt("marca_id"), rs.getString("marca"),
                rs.getString("modelo"),
                rs.getString("numero_serie"),
                rs.getString("hostname"),
                rs.getString("mac_address"),
                rs.getString("ip_address"),
                intONull(rs, "ubicacion_id"), rs.getString("ubicacion"),
                rs.getString("sede"),
                rs.getInt("estado_fisico_id"), rs.getString("estado_fisico"),
                rs.getInt("estado_funcional_id"), rs.getString("estado_funcional"),
                rs.getBoolean("requiere_atencion"),
                aLocalDate(rs.getDate("fecha_levantamiento")),
                null,
                null,
                rs.getString("accesorios"),
                rs.getString("observaciones"),
                rs.getString("responsable"),
                rs.getString("departamento"),
                rs.getString("levantado_por"),
                computo);
    }

    private static Integer intONull(ResultSet rs, String col) throws SQLException {
        int v = rs.getInt(col);
        return rs.wasNull() ? null : v;
    }

    private static LocalDate aLocalDate(Date d) {
        return d == null ? null : d.toLocalDate();
    }

    private static void setDateNullable(PreparedStatement ps, int idx, LocalDate d) throws SQLException {
        if (d == null) ps.setNull(idx, Types.DATE); else ps.setDate(idx, Date.valueOf(d));
    }

    private static void setIntNullable(PreparedStatement ps, int idx, Integer v) throws SQLException {
        if (v == null) ps.setNull(idx, Types.INTEGER); else ps.setInt(idx, v);
    }
  }