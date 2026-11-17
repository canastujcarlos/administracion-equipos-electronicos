package main.java.com.aliprinsa.administracion.gusto.service;

import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/** Reglas de negocio de Teléfonos. Toda escritura exige administrador (se valida aquí, no en la pantalla). */
public class TelefonoService {

    private static final int MAX_MARCA = 100;
    private static final int MAX_OBSERVACIONES = 255;
    private static final int MAX_MOTIVO = 255;
    private static final LocalDate FECHA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final Pattern IMEI = Pattern.compile("^[0-9]{15}$");
    private static final Pattern NUMERO = Pattern.compile("^\\+?[0-9]{8,15}$");
    public static final List<Integer> CAPACIDADES_GB = List.of(16, 32, 64, 128, 256, 512, 1024);

    private final TelefonoRepository repository;

    public TelefonoService(TelefonoRepository repository) {
        this.repository = repository;
    }

    // ---------- consultas (también las puede usar el consultor) ----------

    public List<Telefono> listar(String texto, Boolean asignado) throws Exception { return repository.listar(texto, asignado); }
    public List<Catalogo> marcas() throws Exception { return repository.marcas(); }
    public List<Catalogo> empleadosActivos() throws Exception { return repository.empleadosActivos(); }

    // ---------- escritura ----------

    /** Crea la marca si no existe y la devuelve lista para el combo. */
    public Catalogo crearMarca(String nombre) throws Exception {
        Permisos.exigirAdmin();
        if (nombre == null || nombre.isBlank()) throw new ReglaNegocioException("El nombre de la marca es obligatorio.");
        String n = nombre.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_MARCA) throw new ReglaNegocioException("La marca no puede pasar de " + MAX_MARCA + " caracteres.");
        return new Catalogo(repository.obtenerOCrearMarca(n), n);
    }

    public void crear(String imei, int marcaId, String numero, int capacidadGb) throws Exception {
        Permisos.exigirAdmin();
        repository.insertar(validarImei(imei), validarMarca(marcaId), validarNumero(numero), validarCapacidad(capacidadGb, null));
    }

    public void editar(Telefono original, String imei, int marcaId, String numero, int capacidadGb) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona el teléfono.");
        repository.editar(original, validarImei(imei), validarMarca(marcaId), validarNumero(numero), validarCapacidad(capacidadGb, original.capacidadGb()));
    }

    public void eliminar(Telefono original, String motivo) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona el teléfono.");
        if (motivo == null || motivo.isBlank()) throw new ReglaNegocioException("Indica el motivo de la eliminación.");
        String m = motivo.trim();
        if (m.length() > MAX_MOTIVO) throw new ReglaNegocioException("El motivo no puede pasar de " + MAX_MOTIVO + " caracteres.");
        repository.eliminar(original, m);
    }

    public void asignar(int telefonoId, int empleadoId, LocalDate inicio, String observaciones) throws Exception {
        Permisos.exigirAdmin();
        if (telefonoId <= 0) throw new ReglaNegocioException("Selecciona el teléfono.");
        if (empleadoId <= 0) throw new ReglaNegocioException("Selecciona el empleado.");
        if (inicio == null) throw new ReglaNegocioException("La fecha de inicio es obligatoria.");
        if (inicio.isBefore(FECHA_MINIMA)) throw new ReglaNegocioException("La fecha de inicio no es válida (revisa el año).");
        String obs = (observaciones == null || observaciones.isBlank()) ? null : observaciones.trim();
        if (obs != null && obs.length() > MAX_OBSERVACIONES)
            throw new ReglaNegocioException("Las observaciones no pueden pasar de " + MAX_OBSERVACIONES + " caracteres.");
        repository.asignar(telefonoId, empleadoId, inicio, obs);
    }

    public void finalizar(int asignacionId) throws Exception {
        Permisos.exigirAdmin();
        if (asignacionId <= 0) throw new ReglaNegocioException("Selecciona la asignación.");
        repository.finalizar(asignacionId);
    }

    // ---------- validaciones ----------

    /** Quita espacios y guiones; exige 15 dígitos y dígito verificador correcto (Luhn). */
    static String validarImei(String imei) {
        if (imei == null || imei.isBlank()) throw new ReglaNegocioException("El IMEI es obligatorio.");
        String d = imei.replaceAll("[\\s-]", "");
        if (!IMEI.matcher(d).matches()) throw new ReglaNegocioException("El IMEI debe tener exactamente 15 dígitos.");
        if (!luhnValido(d)) throw new ReglaNegocioException("El IMEI no es válido (el dígito verificador no coincide). Revísalo.");
        return d;
    }

    static boolean luhnValido(String digitos) {
        int suma = 0;
        boolean duplicar = false;
        for (int i = digitos.length() - 1; i >= 0; i--) {
            int n = digitos.charAt(i) - '0';
            if (duplicar) { n *= 2; if (n > 9) n -= 9; }
            suma += n;
            duplicar = !duplicar;
        }
        return suma % 10 == 0;
    }

    /** El número es opcional (un teléfono puede estar sin línea). */
    static String validarNumero(String numero) {
        if (numero == null || numero.isBlank()) return null;
        String n = numero.replaceAll("[\\s-]", "");
        if (!NUMERO.matcher(n).matches())
            throw new ReglaNegocioException("El número debe tener de 8 a 15 dígitos (puede empezar con +) o dejarse vacío.");
        return n;
    }

    private static int validarMarca(int marcaId) {
        if (marcaId <= 0) throw new ReglaNegocioException("Selecciona la marca.");
        return marcaId;
    }

   private static int validarCapacidad(int gb, Integer actual){
       if(!CAPACIDADES_GB.contains(gb) && !(actual!= null && gb== actual))
  throw new ReglaNegocioException("Elige una capacidad de la lista. ");
       return gb;
   }
}