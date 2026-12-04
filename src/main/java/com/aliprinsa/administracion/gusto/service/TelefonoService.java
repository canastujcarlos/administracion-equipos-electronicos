package main.java.com.aliprinsa.administracion.gusto.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/** Reglas de negocio de Teléfonos. Toda escritura exige administrador (se valida aquí, no en la pantalla). */
public class TelefonoService {

    private static final int MAX_NOMBRE = 100;          // marca y proyecto
    private static final int MAX_RESPONSABLE = 150;
    private static final int MAX_OBSERVACIONES = 255;
    /** Motivos permitidos al eliminar (mismos que Equipos y Dispositivos). */
    public static final List<String> MOTIVOS_ELIMINACION = List.of("Vendido", "Irreparable");
    private static final LocalDate FECHA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final Pattern IMEI = Pattern.compile("^[0-9]{15}$");
    private static final Pattern NUMERO = Pattern.compile("^\\+?[0-9]{8,15}$");
    private static final Pattern SIM = Pattern.compile("^[0-9A-Z]{6,25}$");
    public static final List<Integer> CAPACIDADES_GB = List.of(16, 32, 64, 128, 256, 512, 1024);

    private final TelefonoRepository repository;

    public TelefonoService(TelefonoRepository repository) {
        this.repository = repository;
    }

    // ---------- consultas (también las puede usar el consultor) ----------

    public List<Telefono> listar(String texto, Boolean asignado) throws Exception { return repository.listar(texto, asignado); }
    public List<Catalogo> marcas() throws Exception { return repository.marcas(); }
    public List<Catalogo> proyectos() throws Exception { return repository.proyectos(); }
    public List<Catalogo> empleadosActivos() throws Exception { return repository.empleadosActivos(); }

    // ---------- escritura ----------

    /** Crea la marca si no existe y la devuelve lista para el combo. */
    public Catalogo crearMarca(String nombre) throws Exception {
        Permisos.exigirAdmin();
        String n = limpiarNombre(nombre, "marca");
        return new Catalogo(repository.obtenerOCrearMarca(n), n);
    }

    /** Crea el proyecto si no existe y lo devuelve listo para el combo. */
    public Catalogo crearProyecto(String nombre) throws Exception {
        Permisos.exigirAdmin();
        String n = limpiarNombre(nombre, "proyecto");
        return new Catalogo(repository.obtenerOCrearProyecto(n), n);
    }
    
    
    /** Cuántos teléfonos tiene este proyecto, para avisar al usuario antes de eliminarlo. */
    public int contarTelefonosPorProyecto(int proyectoId) throws Exception {
        return repository.contarTelefonosPorProyecto(proyectoId);
    }

    /** Elimina el proyecto del catálogo. Los teléfonos que lo tenían quedan sin proyecto (no se tocan ni se borran). */
    public void eliminarProyecto(int proyectoId) throws Exception {
        Permisos.exigirAdmin();
        if (proyectoId <= 0) throw new ReglaNegocioException("Selecciona el proyecto.");
        repository.eliminarProyecto(proyectoId);
    }

    public void crear(String imei, Integer marcaId, String numero, Integer capacidadGb,
                      String sim, Integer proyectoId, String responsable) throws Exception {
        Permisos.exigirAdmin();
        String i = validarImei(imei), n = validarNumero(numero), s = validarSim(sim);
        exigirIdentificador(i, n, s);
        repository.insertar(i, validarId(marcaId), n, validarCapacidad(capacidadGb, null),
                s, validarId(proyectoId), validarResponsable(responsable));
    }

    public void editar(Telefono original, String imei, Integer marcaId, String numero, Integer capacidadGb,
                       String sim, Integer proyectoId, String responsable) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona el teléfono.");
        String i = validarImei(imei), n = validarNumero(numero), s = validarSim(sim);
        exigirIdentificador(i, n, s);
        repository.editar(original, i, validarId(marcaId), n, validarCapacidad(capacidadGb, original.capacidadGb()),
                s, validarId(proyectoId), validarResponsable(responsable));
    }

    public void eliminar(Telefono original, String motivo) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona el teléfono.");
        if (motivo == null || !MOTIVOS_ELIMINACION.contains(motivo))
            throw new ReglaNegocioException("Selecciona el motivo: Vendido o Irreparable.");
        repository.eliminar(original, motivo);
    }

        public void asignar(int telefonoId, Integer empleadoId, String nombreLibre, LocalDate inicio, String observaciones) throws Exception {
        Permisos.exigirAdmin();
        if (telefonoId <= 0) throw new ReglaNegocioException("Selecciona el teléfono.");
        String nombre = (nombreLibre == null || nombreLibre.isBlank()) ? null : nombreLibre.trim().replaceAll("\\s+", " ");
        Integer empId = (empleadoId == null || empleadoId <= 0) ? null : empleadoId;
        if (empId == null && nombre == null) throw new ReglaNegocioException("Indica a quién se le asigna el teléfono.");
        if (nombre != null && nombre.length() > 150) throw new ReglaNegocioException("El nombre no puede pasar de 150 caracteres.");
        if (inicio == null) throw new ReglaNegocioException("La fecha de inicio es obligatoria.");
        if (inicio.isBefore(FECHA_MINIMA)) throw new ReglaNegocioException("La fecha de inicio no es válida (revisa el año).");
        String obs = (observaciones == null || observaciones.isBlank()) ? null : observaciones.trim();
        if (obs != null && obs.length() > MAX_OBSERVACIONES)
            throw new ReglaNegocioException("Las observaciones no pueden pasar de " + MAX_OBSERVACIONES + " caracteres.");
        repository.asignar(telefonoId, empId, nombre, inicio, obs);
    }

    public void finalizar(int asignacionId) throws Exception {
        Permisos.exigirAdmin();
        if (asignacionId <= 0) throw new ReglaNegocioException("Selecciona la asignación.");
        repository.finalizar(asignacionId);
    }

    /** Renueva la asignación vigente al mismo empleado, reiniciando la fecha (y por tanto la renovación) a hoy. */
        public void renovar(Telefono original) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona el teléfono.");
        if (!original.asignado()) throw new ReglaNegocioException("Ese teléfono no tiene un responsable asignado.");
        repository.renovar(original.id());
    }

    // ---------- validaciones (package-private: también las usa la importación) ----------

    private static String limpiarNombre(String nombre, String que) {
        if (nombre == null || nombre.isBlank()) throw new ReglaNegocioException("El nombre del " + que + " es obligatorio.");
        String n = nombre.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_NOMBRE)
            throw new ReglaNegocioException("El " + que + " no puede pasar de " + MAX_NOMBRE + " caracteres.");
        return n;
    }

    /** Opcional. Quita espacios y guiones; si viene, exige 15 dígitos y dígito verificador correcto (Luhn). */
    static String validarImei(String imei) {
        if (imei == null || imei.isBlank()) return null;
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

    /** Opcional (un teléfono puede estar sin línea). */
    static String validarNumero(String numero) {
        if (numero == null || numero.isBlank()) return null;
        String n = numero.replaceAll("[\\s-]", "");
        if (!NUMERO.matcher(n).matches())
            throw new ReglaNegocioException("El número debe tener de 8 a 15 dígitos (puede empezar con +) o dejarse vacío.");
        return n;
    }

    /** Opcional. De 6 a 25 caracteres (letras y números); se guarda en mayúsculas. */
    static String validarSim(String sim) {
        if (sim == null || sim.isBlank()) return null;
        String s = sim.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!SIM.matcher(s).matches())
            throw new ReglaNegocioException("La SIM debe tener de 6 a 25 caracteres (solo letras y números).");
        return s;
    }

    /** Texto libre (puede ser de otra empresa). Opcional. */
    static String validarResponsable(String responsable) {
        if (responsable == null || responsable.isBlank()) return null;
        String r = responsable.trim().replaceAll("\\s+", " ");
        if (r.length() > MAX_RESPONSABLE)
            throw new ReglaNegocioException("El responsable no puede pasar de " + MAX_RESPONSABLE + " caracteres.");
        return r;
    }

    private static void exigirIdentificador(String imei, String numero, String sim) {
        if (imei == null && numero == null && sim == null)
            throw new ReglaNegocioException("Indica al menos el número, la SIM o el IMEI.");
    }

    private static Integer validarId(Integer id) {
        return (id == null || id <= 0) ? null : id;
    }

    private static Integer validarCapacidad(Integer gb, Integer actual) {
        if (gb == null) return null;
        if (!CAPACIDADES_GB.contains(gb) && !gb.equals(actual))
            throw new ReglaNegocioException("Elige una capacidad de la lista.");
        return gb;
    }
}