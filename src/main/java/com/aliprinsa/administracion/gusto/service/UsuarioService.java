package main.java.com.aliprinsa.administracion.gusto.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Usuario;
import main.java.com.aliprinsa.administracion.gusto.repository.UsuarioRepository;
import main.java.com.aliprinsa.administracion.gusto.security.jbcrypt.BCrypt;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.model.Empleado;

public class UsuarioService {

    private static final Pattern CORREO = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MIN_PASSWORD = 8;
    private static final int MAX_USERNAME = 50;   // usuarios.username es varchar(50)
    private static final int MAX_NOMBRE = 100;    // empleados.nombres y apellidos son varchar(100)

    /** BCrypt solo considera los primeros 72 bytes de la contrasena; mas alla se ignoran. */
    private static final int MAX_PASSWORD_BYTES = 72;

    /** Costo de BCrypt: 12 rondas es un valor razonable hoy (el valor por defecto es 10). */

    private final UsuarioRepository repository;

    public UsuarioService(UsuarioRepository repository) {
        this.repository = repository;
    }

    public List<Usuario> listar(String texto, Integer rolId) throws Exception {
        Permisos.exigirAdmin();
        return repository.listar(texto, rolId);
    }

    public List<Catalogo> roles() throws Exception { return repository.catalogo("roles"); }
    public List<Catalogo> departamentos() throws Exception { return repository.catalogo("departamentos"); }
    public List<Empleado> empleadosSinCuenta()throws Exception{
     Permisos.exigirAdmin();
     return repository.empleadosSinCuenta();
    }
    /**
     * Crea (id == null) o actualiza un usuario. password solo se usa al crear.
     * usernameActual = quien está logueado (para impedir que se quite el rol o se desactive).
     * Lanza ReglaNegocioException con un mensaje listo para mostrar.
     */
    public void guardar(Usuario in, String password, String usernameActual) throws Exception {
        Permisos.exigirAdmin();
        Usuario u = normalizar(in);
        validar(u);

    if (u.id() == null) {
     validarPassword(password);
    if (repository.existeCorreo(u.username(), u.empleadoId()))
        throw new ReglaNegocioException("Ya existe un empleado o usuario con el correo " + u.username()
                + ". Si es la misma persona, elígela en \"Empleado existente\".");
    if (u.empleadoId() == null && repository.existeEmpleado(u.nombres(), u.apellidos()))
        throw new ReglaNegocioException("Ya existe un empleado con ese nombre. Si es la misma persona y aún no "
                + "tiene cuenta, elígela en \"Empleado existente\"; si es otra, diferéncialas (por ejemplo con una inicial).");
    repository.crear(u, hash(password));
        } else {
            boolean esUnoMismo = u.username().equalsIgnoreCase(usernameActual);
            if (esUnoMismo && (!u.activo() || u.rolId() != repository.rolIdDe("Administrador")))
                throw new ReglaNegocioException("No puedes quitarte el rol de administrador ni desactivarte a ti mismo.");
            repository.actualizar(u);
        }
    }

    public void cambiarPassword(int usuarioId, String nueva) throws Exception {
        Permisos.exigirAdmin();
        validarPassword(nueva);
        repository.cambiarPassword(usuarioId, hash(nueva));
    }

    // ---------- reglas ----------

            private void validar(Usuario u) {
        if (u.nombres() == null) throw new ReglaNegocioException("Los nombres son obligatorios.");
        if (u.nombres().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("Los nombres no pueden pasar de " + MAX_NOMBRE + " caracteres.");
        if (u.apellidos() == null) throw new ReglaNegocioException("Los apellidos son obligatorios.");
        if (u.apellidos().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("Los apellidos no pueden pasar de " + MAX_NOMBRE + " caracteres.");
        if (u.username() == null || !CORREO.matcher(u.username()).matches())
            throw new ReglaNegocioException("Ingresa un correo válido.");
        if (u.username().length() > MAX_USERNAME)
            throw new ReglaNegocioException("El correo no puede pasar de " + MAX_USERNAME + " caracteres.");
        if (u.departamentoId() <= 0) throw new ReglaNegocioException("Selecciona el departamento.");
        if (u.rolId() <= 0) throw new ReglaNegocioException("Selecciona el rol.");
    }

    private void validarPassword(String p) {
        if (p == null || p.length() < MIN_PASSWORD)
            throw new ReglaNegocioException("La contraseña debe tener al menos " + MIN_PASSWORD + " caracteres.");
        if (p.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES)
            throw new ReglaNegocioException("La contraseña es demasiado larga (máximo " + MAX_PASSWORD_BYTES + " bytes; "
                    + "con tildes o símbolos especiales equivale a menos caracteres).");
    }

    private static String hash(String password) {
     return AuthService.hashear(password);
    }

    private Usuario normalizar(Usuario u) {
        return new Usuario(u.id(), limpiar(u.username()),
                u.rolId(), u.rol(), u.empleadoId(),
                limpiar(u.nombres()), limpiar(u.apellidos()),
                u.departamentoId(), u.departamento(), u.activo());
    }

    private static String limpiar(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
    
    /** Devuelve true si también se eliminó el registro de empleado (no tenía historial). */
    public boolean eliminar(int usuarioId, String usernameActual) throws Exception {
    Permisos.exigirAdmin();
    return repository.eliminar(usuarioId, usernameActual);
  }
}