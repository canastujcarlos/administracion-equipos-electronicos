package main.java.com.aliprinsa.administracion.gusto.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.model.Asignacion;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.repository.AsignacionRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

public class AsignacionService {

    private final AsignacionRepository repository;
    
    private static final int MAX_TEXTO = 100;
    private static final int MAX_OBSERVACIONES = 255;   // verifica que asignaciones.observaciones admita al menos esto
    private static final LocalDate FECHA_MINIMA = LocalDate.of(2000, 1, 1);
    private static final Pattern CORREO_VALIDO =
        Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");


    public AsignacionService(AsignacionRepository repository) {
        this.repository = repository;
    }

    public List<Asignacion> listar(String texto, Boolean vigente) throws Exception {
        return repository.listar(texto, vigente);
    }

    public List<Catalogo> equiposDisponibles() throws Exception { return repository.equiposDisponibles(); }
    public List<Catalogo> empleadosActivos() throws Exception { return repository.empleadosActivos(); }

    public List<Catalogo> departamentos() throws Exception { return repository.departamentos(); }

    /** Crea un empleado sin cuenta de acceso y lo devuelve listo para el combo. */
    public Catalogo crearEmpleado(String nombres, String apellidos, String correo, int departamentoId) throws Exception {
        Permisos.exigirAdmin();
    if (nombres == null || nombres.isBlank()) throw new ReglaNegocioException("Los nombres son obligatorios.");
    if (apellidos == null || apellidos.isBlank()) throw new ReglaNegocioException("Los apellidos son obligatorios.");
    nombres = nombres.trim();
    apellidos = apellidos.trim();
    if (nombres.length() > MAX_TEXTO || apellidos.length() > MAX_TEXTO)
        throw new ReglaNegocioException("Nombres y apellidos no pueden pasar de " + MAX_TEXTO + " caracteres.");
    if (departamentoId <= 0) throw new ReglaNegocioException("Selecciona el departamento.");

    String mail = (correo == null || correo.isBlank()) ? null : correo.trim().toLowerCase(Locale.ROOT);
    
    if (mail != null) {
        if (mail.length() > MAX_TEXTO || !CORREO_VALIDO.matcher(mail).matches())
            throw new ReglaNegocioException("Ingresa un correo válido o déjalo vacío.");
        if (repository.existeCorreo(mail))
            throw new ReglaNegocioException("Ya existe un empleado con ese correo.");
    }
    if (repository.existeEmpleado(nombres, apellidos))
    throw new ReglaNegocioException("Ya existe un empleado con ese nombre. Elígelo en la lista; si es otra persona, diferéncialas (por ejemplo con una inicial).");

    int id = repository.crearEmpleado(nombres, apellidos, mail, departamentoId);
    return new Catalogo(id, nombres + " " + apellidos);
    }
    
    public void asignar(int equipoId, int empleadoId, LocalDate inicio, String observaciones) throws Exception {
        Permisos.exigirAdmin();
        if (equipoId <= 0) throw new ReglaNegocioException("Selecciona el equipo.");
        if (empleadoId <= 0) throw new ReglaNegocioException("Selecciona el empleado.");
        validarInicio(inicio);

        String obs = normalizarObservaciones(observaciones);
        repository.insertar(equipoId, empleadoId, inicio, obs);
    }

    /**
     * Corrige una asignacion: empleado (solo si esta vigente), fechas y observaciones.
     * 'original' es la fila tal como la vio el usuario; si otro la cambio, no se guarda.
     * 'fin' debe ir null si la asignacion esta vigente y con fecha si esta finalizada.
     */
    public void editar(Asignacion original, int empleadoId, LocalDate inicio, LocalDate fin,
                       String observaciones) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona la asignación.");
        if (empleadoId <= 0) throw new ReglaNegocioException("Selecciona el empleado.");
        validarInicio(inicio);
        if (original.vigente()) {
            if (fin != null)
                throw new ReglaNegocioException(
                        "Una asignación vigente no tiene fecha de fin. Para cerrarla usa \"Finalizar asignación\".");
        } else {
            if (fin == null) throw new ReglaNegocioException("La fecha de fin es obligatoria en una asignación finalizada.");
            if (fin.isBefore(inicio))
                throw new ReglaNegocioException("La fecha de fin no puede ser anterior a la de inicio.");
        }
        repository.editar(original, empleadoId, inicio, fin, normalizarObservaciones(observaciones));
    }

    /** Elimina una asignacion registrada por error (las reglas estrictas viven en el repository). */
    public void eliminar(Asignacion original) throws Exception {
        Permisos.exigirAdmin();
        if (original == null) throw new ReglaNegocioException("Selecciona la asignación.");
        repository.eliminar(original);
    }

    private static void validarInicio(LocalDate inicio) {
        if (inicio == null) throw new ReglaNegocioException("La fecha de inicio es obligatoria.");
        if (inicio.isBefore(FECHA_MINIMA))
            throw new ReglaNegocioException("La fecha de inicio no es válida (revisa el año).");
    }

    private static String normalizarObservaciones(String observaciones) {
        String obs = (observaciones == null || observaciones.isBlank()) ? null : observaciones.trim();
        if (obs != null && obs.length() > MAX_OBSERVACIONES)
            throw new ReglaNegocioException("Las observaciones no pueden pasar de " + MAX_OBSERVACIONES + " caracteres.");
        return obs;
    }

    public void finalizar(int asignacionId) throws Exception {
        Permisos.exigirAdmin();
        repository.finalizar(asignacionId);
    }
}