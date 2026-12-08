package main.java.com.aliprinsa.administracion.gusto.service;

import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Dispositivo;
import main.java.com.aliprinsa.administracion.gusto.repository.DispositivoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

/** Reglas de negocio de "otros dispositivos". Toda escritura exige administrador (se valida aquí, no en la pantalla). */
public class DispositivoService {

    /** Motivos permitidos al eliminar (mismos que Equipos). */
    public static final List<String> MOTIVOS_ELIMINACION = List.of("Vendido", "Irreparable");

    private static final int MAX_CODIGO = 50;
    private static final int MAX_MODELO = 100;
    private static final int MAX_SERIE = 100;
    private static final int MAX_NOMBRE = 100;          // tipo, marca, sede, ubicación
    private static final int MAX_OBSERVACIONES = 1000;
    private static final int MAX_OBS_ASIGNACION = 255;
    private static final int MAX_RESPONSABLE = 150;     // asignaciones_dispositivo.responsable_libre es varchar(150)
    private static final LocalDate FECHA_MINIMA = LocalDate.of(2000, 1, 1);

    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");

    private final DispositivoRepository repository;

    public DispositivoService(DispositivoRepository repository) {
        this.repository = repository;
    }

    // ---------- consultas (también las puede usar el consultor) ----------

    public List<Dispositivo> listar(String texto, Integer tipoId, Integer estadoId) throws Exception {
        return repository.listar(texto, tipoId, estadoId);
    }
    public List<Catalogo> tipos() throws Exception { return repository.catalogo("tipos_dispositivo"); }
    public List<Catalogo> marcas() throws Exception { return repository.catalogo("marcas"); }
    public List<Catalogo> sedes() throws Exception { return repository.catalogo("sedes"); }
    public List<Catalogo> estadosFisicos() throws Exception { return repository.catalogo("estados_fisicos"); }
    public List<Catalogo> estadosFuncionales() throws Exception { return repository.catalogo("estados_funcionales"); }
    public List<Catalogo> ubicacionesPorSede(int sedeId) throws Exception { return repository.ubicacionesPorSede(sedeId); }
    public List<Catalogo> empleadosActivos() throws Exception { return repository.empleadosActivos(); }

    // ---------- catálogos editables ----------

    /** Devuelve el tipo existente (mouse = Mouse) o lo crea. */
    public Catalogo crearTipo(String nombre) throws Exception {
        Permisos.exigirAdmin();
        return repository.obtenerOCrearTipo(nombreValido(nombre, "tipo de dispositivo"));
    }

    public Catalogo crearMarca(String nombre) throws Exception {
        Permisos.exigirAdmin();
        return repository.obtenerOCrearMarca(nombreValido(nombre, "marca"));
    }

    // ---------- escritura ----------

    /** Crea (id == null) o actualiza. Sede y ubicación llegan como texto; el repository las crea si no existen. */
    public void guardar(Dispositivo in) throws Exception {
        Permisos.exigirAdmin();
        Dispositivo d = normalizar(in);
        validar(d);

        if (repository.existe("codigo_inventario", d.codigoInventario(), d.id()))
            throw new ReglaNegocioException("Ya existe un dispositivo con el código de inventario " + d.codigoInventario() + ".");
        if (d.numeroSerie() != null && repository.existe("numero_serie", d.numeroSerie(), d.id()))
            throw new ReglaNegocioException("Ya existe un dispositivo con el número de serie " + d.numeroSerie() + ".");

        if (d.id() == null) repository.insertar(d);
        else repository.actualizar(d);
    }

    public void darDeBaja(int dispositivoId) throws Exception {
        Permisos.exigirAdmin();
        if (!repository.darDeBaja(dispositivoId))
            throw new ReglaNegocioException("El dispositivo ya está dado de baja.");
    }

    public void recuperar(int dispositivoId, int estadoFuncionalId) throws Exception {
        Permisos.exigirAdmin();
        Catalogo destino = estadosFuncionales().stream()
                .filter(c -> c.id() == estadoFuncionalId)
                .findFirst()
                .orElseThrow(() -> new ReglaNegocioException("Selecciona un estado válido."));
        if (EstadosFuncionales.categoria(destino.nombre()) == EstadosFuncionales.Categoria.BAJA)
            throw new ReglaNegocioException("Elige un estado distinto de \"Fuera de servicio\".");
        if (!repository.recuperar(dispositivoId, estadoFuncionalId))
            throw new ReglaNegocioException("El dispositivo no se puede recuperar: no está dado de baja o ya fue eliminado.");
    }

    public void eliminar(int dispositivoId, String motivo) throws Exception {
        Permisos.exigirAdmin();
        if (motivo == null || !MOTIVOS_ELIMINACION.contains(motivo))
            throw new ReglaNegocioException("Selecciona el motivo: Vendido o Irreparable.");
        if (!repository.eliminar(dispositivoId, motivo))
            throw new ReglaNegocioException(
                    "Solo se puede eliminar un dispositivo que esté dado de baja y que no haya sido eliminado antes.");
    }
    
    public void eliminarSede(int sedeId) throws Exception{
        Permisos.exigirAdmin();
        if(sedeId <= 0) throw new ReglaNegocioException("Selecciona la sede que quieres eliminar");
        if(!repository.eliminarSede(sedeId))
           throw new ReglaNegocioException("Esa sede ya no existe. Actualiza la lista");
    }

    /** empleadoId != null = empleado de la lista; si no, nombreLibre (persona de otra empresa). */
    public void asignar(int dispositivoId, Integer empleadoId, String nombreLibre,
                        LocalDate inicio, String observaciones) throws Exception {
        Permisos.exigirAdmin();
        if (dispositivoId <= 0) throw new ReglaNegocioException("Selecciona el dispositivo.");
        String libre = limpiar(nombreLibre);
        if (empleadoId == null && libre == null)
            throw new ReglaNegocioException("Escribe o elige quién será el responsable.");
        if (libre != null) {
            libre = libre.replaceAll("\\s+", " ");
            if (libre.length() > MAX_RESPONSABLE)
                throw new ReglaNegocioException("El responsable no puede pasar de " + MAX_RESPONSABLE + " caracteres.");
        }
        if (inicio == null) throw new ReglaNegocioException("La fecha de inicio es obligatoria.");
        if (inicio.isBefore(FECHA_MINIMA)) throw new ReglaNegocioException("La fecha de inicio no es válida (revisa el año).");
        String obs = limpiar(observaciones);
        if (obs != null && obs.length() > MAX_OBS_ASIGNACION)
            throw new ReglaNegocioException("Las observaciones no pueden pasar de " + MAX_OBS_ASIGNACION + " caracteres.");
        repository.asignar(dispositivoId, empleadoId, libre, inicio, obs);
    }

    public void finalizar(int asignacionId) throws Exception {
        Permisos.exigirAdmin();
        if (asignacionId <= 0) throw new ReglaNegocioException("Selecciona la asignación.");
        repository.finalizar(asignacionId);
    }

    // ---------- reglas ----------

    private void validar(Dispositivo d) {
        if (d.codigoInventario() == null) throw new ReglaNegocioException("El código de inventario es obligatorio.");
        if (d.codigoInventario().length() > MAX_CODIGO)
            throw new ReglaNegocioException("El código no puede pasar de " + MAX_CODIGO + " caracteres.");
        if (d.tipoId() <= 0) throw new ReglaNegocioException("Selecciona el tipo de dispositivo.");
        if (d.marcaId() <= 0) throw new ReglaNegocioException("Selecciona la marca.");
        if (d.modelo() == null) throw new ReglaNegocioException("El modelo es obligatorio.");
        if (d.modelo().length() > MAX_MODELO)
            throw new ReglaNegocioException("El modelo no puede pasar de " + MAX_MODELO + " caracteres.");
        if (d.numeroSerie() != null && d.numeroSerie().length() > MAX_SERIE)
            throw new ReglaNegocioException("El número de serie no puede pasar de " + MAX_SERIE + " caracteres.");
        if (d.estadoFisicoId() <= 0) throw new ReglaNegocioException("Selecciona el estado físico.");
        if (d.estadoFuncionalId() <= 0) throw new ReglaNegocioException("Selecciona el estado funcional.");
        if (d.ipAddress() != null && !IPV4.matcher(d.ipAddress()).matches())
            throw new ReglaNegocioException("La dirección IP debe tener el formato 192.168.1.10.");
        if (d.observaciones() != null && d.observaciones().length() > MAX_OBSERVACIONES)
            throw new ReglaNegocioException("Las observaciones no pueden pasar de " + MAX_OBSERVACIONES + " caracteres.");

        // Sede y ubicación van juntas: no hay ubicación sin sede ni sede sin ubicación
        if (d.ubicacion() != null && d.sede() == null)
            throw new ReglaNegocioException("Indica la sede de la ubicación.");
        if (d.sede() != null && d.ubicacion() == null)
            throw new ReglaNegocioException("Indica también la ubicación dentro de la sede.");
        if (d.sede() != null && d.sede().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("La sede no puede pasar de " + MAX_NOMBRE + " caracteres.");
        if (d.ubicacion() != null && d.ubicacion().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("La ubicación no puede pasar de " + MAX_NOMBRE + " caracteres.");
    }

    /** Quita espacios y convierte vacíos en null (numero_serie es UNIQUE: "" se repetiría). */
    private Dispositivo normalizar(Dispositivo d) {
        return new Dispositivo(d.id(), limpiar(d.codigoInventario()),
                d.tipoId(), d.tipo(), d.marcaId(), d.marca(),
                limpiar(d.modelo()), limpiar(d.numeroSerie()), limpiar(d.ipAddress()),
                d.ubicacionId(), limpiar(d.ubicacion()), limpiar(d.sede()),
                d.estadoFisicoId(), d.estadoFisico(),
                d.estadoFuncionalId(), d.estadoFuncional(),
                d.requiereAtencion(), limpiar(d.observaciones()),
                d.responsable(), d.asignacionId(), d.empleadoId());
    }

    private static String nombreValido(String nombre, String etiqueta) {
        if (nombre == null || nombre.isBlank()) throw new ReglaNegocioException("El " + etiqueta + " es obligatorio.");
        String n = nombre.trim().replaceAll("\\s+", " ");
        if (n.length() > MAX_NOMBRE)
            throw new ReglaNegocioException("El " + etiqueta + " no puede pasar de " + MAX_NOMBRE + " caracteres.");
        return n;
    }

    private static String limpiar(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}