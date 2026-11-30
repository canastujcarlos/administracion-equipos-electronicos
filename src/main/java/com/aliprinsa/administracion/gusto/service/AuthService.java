package main.java.com.aliprinsa.administracion.gusto.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.dto.request.LoginDTORequest;
import main.java.com.aliprinsa.administracion.gusto.dto.response.LoginDTOResponse;
import main.java.com.aliprinsa.administracion.gusto.model.Departamento;
import main.java.com.aliprinsa.administracion.gusto.repository.AuthRepository;
import main.java.com.aliprinsa.administracion.gusto.security.jbcrypt.BCrypt;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/**
 * Lógica de autenticación y registro.
 * Todo mensaje pensado para el usuario se lanza como ReglaNegocioException;
 * cualquier otra excepción se trata como error inesperado (código + log).
 *
 * @author admin.practicas
 */
public class AuthService {

    private static final int PASSWORD_MIN = 8;       // ajusta si tu política es otra
    private static final int PASSWORD_MAX_BYTES = 72; // límite real de BCrypt
    private static final int CORREO_MAX = 50;        // ajusta al tamaño de tu columna
    private static final int NOMBRE_MAX = 100;      // ajusta al tamaño de tus columnas
    private static final int MAX_INTENTOS = 5;
    private static final int MINUTOS_BLOQUEO = 5;
    /** Costo único de BCrypt: toda contraseña nueva (registro o creada por un admin) se hashea con este valor. */
    public static final int BCRYPT_RONDAS = 12;

    private static final Pattern CORREO_VALIDO =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /**
     * Hash falso con el mismo costo que los hashes reales. Se usa cuando el correo
     * no existe, para que "no existe" y "contraseña incorrecta" tarden lo mismo.
     */
    private static final String HASH_FALSO = BCrypt.hashpw("no-es-una-clave-real", BCrypt.gensalt(BCRYPT_RONDAS));

    
    private final AuthRepository authRepository;

    public AuthService(AuthRepository authRepository) {
        this.authRepository = authRepository;
    }

    /** Login: mismo mensaje para "no existe" y "contraseña incorrecta". Bloquea tras 5 fallos. */
    public LoginDTOResponse login(LoginDTORequest req) throws Exception {
    if (req == null || req.getEmail() == null || req.getPassword() == null
            || req.getEmail().isBlank() || req.getPassword().isEmpty()) {
        throw new ReglaNegocioException("Ingresa tu correo y contraseña.");
    }
    String correo = req.getEmail().trim();
    
    // Cuenta bloqueada: se rechaza antes de revisar la contraseña (aunque sea la correcta)
    exigirNoBloqueado(correo);

    LoginDTOResponse response =
            authRepository.findUserbyEmail(new LoginDTORequest(correo, req.getPassword()));
    String hashGuardado = (response != null && response.getContrasena() != null)
            ? response.getContrasena()
            : null;

    // Siempre se ejecuta checkpw (contra el hash real o el falso) para igualar tiempos
    boolean coincide = BCrypt.checkpw(req.getPassword(),
            hashGuardado != null ? hashGuardado : HASH_FALSO);

            if (hashGuardado == null || !coincide) {
        authRepository.registrarFallo(correo, MAX_INTENTOS, MINUTOS_BLOQUEO);
        exigirNoBloqueado(correo);   // si este fue el 5.º fallo, avisa de inmediato

        int restantes = MAX_INTENTOS - authRepository.intentosFallidos(correo);
        if (restantes > 0 && restantes <= 2) {
            throw new ReglaNegocioException("Correo o contraseña incorrectos. Te quedan " + restantes
                    + (restantes == 1 ? " intento" : " intentos")
                    + " antes de que la cuenta se bloquee por " + MINUTOS_BLOQUEO + " minutos.");
        }
        throw new ReglaNegocioException("Correo o contraseña incorrectos.");
    }
    

    authRepository.limpiarIntentos(correo);
    return response;
    }

    private void exigirNoBloqueado(String correo) throws Exception {
    long seg = authRepository.segundosDeBloqueo(correo);
    if (seg > 0) {
        long min = (seg + 59) / 60;
        throw new ReglaNegocioException("Demasiados intentos fallidos. Intenta de nuevo en "
                + min + (min == 1 ? " minuto." : " minutos."));
     }
    }

    public List<Departamento> listarDepartamentos() throws Exception {
        return authRepository.listarDepartamentos();
    }

    public void registrar(String nombres, String apellidos, String correo,
                          int departamentoId, String password) throws Exception {
        // 1) Validar y normalizar (el correo se guarda en minúsculas, igual que en el login)
        if (nombres == null || nombres.isBlank() || apellidos == null || apellidos.isBlank()) {
            throw new ReglaNegocioException("Ingresa tus nombres y apellidos.");
        }
        nombres = nombres.trim();
        apellidos = apellidos.trim();
        if (nombres.length() > NOMBRE_MAX || apellidos.length() > NOMBRE_MAX) {
            throw new ReglaNegocioException("Nombres y apellidos no pueden superar "
                    + NOMBRE_MAX + " caracteres.");
        }

        if (correo == null || correo.isBlank()) {
            throw new ReglaNegocioException("Ingresa tu correo.");
        }
        
        correo = correo.trim();
        
        if (correo.length() > CORREO_MAX) {
            throw new ReglaNegocioException("El correo no puede pasar de " + CORREO_MAX + " caracteres.");
        }
        if (!CORREO_VALIDO.matcher(correo).matches()) {
            throw new ReglaNegocioException("Ingresa un correo válido.");
        }

        if (departamentoId <= 0) {
            throw new ReglaNegocioException("Selecciona un departamento.");
        }

        if (password == null || password.length() < PASSWORD_MIN) {
            throw new ReglaNegocioException("La contraseña debe tener al menos "
                    + PASSWORD_MIN + " caracteres.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) {
            throw new ReglaNegocioException("La contraseña es demasiado larga.");
        }

        // 2) Regla de negocio: correo único
        if (authRepository.existeCorreo(correo)) {
            throw new ReglaNegocioException("Ese correo ya está registrado.");
        }

        // 3) Guardar con hash. Si dos personas se registran a la vez con el mismo correo,
        //    la restricción UNIQUE de la BD lo detiene y ManejadorErrores muestra el
        //    mensaje de "ya existe un registro".
        String hash = hashear(password);
        authRepository.registrarEmpleadoYUsuario(nombres, apellidos, correo, departamentoId, hash);
    }
    
    //unico punto donde se hashea una contraseña nueva
    
    public static String hashear(String password) {
    return BCrypt.hashpw(password, BCrypt.gensalt(BCRYPT_RONDAS));
 }
}