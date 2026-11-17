package main.java.com.aliprinsa.administracion.gusto.service;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.DatosComputo;
import main.java.com.aliprinsa.administracion.gusto.model.Equipo;
import main.java.com.aliprinsa.administracion.gusto.repository.EquipoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class EquipoService {

    /** Mismos valores que la plantilla de Excel y que el ENUM de equipos_computo.tipo_disco. */
    public static final List<String> TIPOS_DISCO = List.of(
            "SSD SATA", "SSD NVMe", "HDD", "eMMC", "Mixto", "No identificado");
    
    /** Motivos permitidos al eliminar un equipo. */
    public static final List<String> MOTIVOS_ELIMINACION = List.of("Vendido", "Irreparable");

    /** Sugerencias para Dominio / Grupo de trabajo (el campo sigue siendo editable). */
    public static final List<String> DOMINIOS = List.of(
            "ALIPRINSANET.local", "Grupo de trabajo", "Otro", "Pendiente verificar");

    private static final int MAX_NOMBRE = 100;

    /** Codigo de error de MySQL para "Duplicate entry" (clave unica repetida). */
    private static final int MYSQL_DUPLICADO = 1062;

    private static final Pattern MAC = Pattern.compile("^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$");
    private static final Pattern IPV4 = Pattern.compile(
            "^((25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)$");

    private final EquipoRepository repository;

    public EquipoService(EquipoRepository repository) {
        this.repository = repository;
    }

    public List<Equipo> listar(String texto, Integer tipoId, Integer estadoId) throws Exception {
        return repository.listar(texto, tipoId, estadoId);
    }

    /** Solo los tipos de computadora (Laptop, Desktop). guardar() valida contra esta lista. */
    public List<Catalogo> tipos() throws Exception {
        return repository.catalogo("tipos_equipo").stream()
                .filter(t -> TiposEquipo.requiereComputo(t.nombre()))
                .toList();
    }
    public List<Catalogo> marcas() throws Exception { return repository.catalogo("marcas"); }
    public List<Catalogo> sedes() throws Exception { return repository.catalogo("sedes"); }
    public List<Catalogo> ubicaciones() throws Exception { return repository.catalogo("ubicaciones"); }
    public List<Catalogo> ubicacionesPorSede(Integer sedeId) throws Exception { return repository.ubicacionesPorSede(sedeId); }
    public List<Catalogo> estadosFisicos() throws Exception { return repository.catalogo("estados_fisicos"); }
    public List<Catalogo> estadosFuncionales() throws Exception { return repository.catalogo("estados_funcionales"); }
    public List<Catalogo> sistemasOperativos() throws Exception { return repository.catalogo("sistemas_operativos"); }

    /**
     * Crea (id == null) o actualiza un equipo. Lanza ReglaNegocioException con un
     * mensaje listo para mostrar al usuario si algo no cumple las reglas.
     * La sede y la ubicacion llegan como TEXTO (e.sede(), e.ubicacion()); el repository
     * las busca por nombre y las crea si no existen.
     */
    public void guardar(Equipo in, String usernameActual) throws Exception {
        Permisos.exigirAdmin();
        Equipo e = normalizar(in);
        validar(e);

        // Los datos de computo solo existen en equipos tipo PC (la regla vive en TiposEquipo).
        // Aqui se exige tambien, para que ninguna pantalla pueda saltarsela.
        Catalogo tipo = tipos().stream()
                .filter(t -> t.id() == e.tipoId())
                .findFirst()
                .orElseThrow(() -> new ReglaNegocioException("Selecciona un tipo de computadora válido (Laptop o Desktop)."));
        if (e.computo() != null && !TiposEquipo.requiereComputo(tipo.nombre()))
            throw new ReglaNegocioException(
                    "Los datos de cómputo (CPU, RAM, disco...) solo aplican a computadoras (Laptop o Desktop).");

        if (repository.existe("codigo_inventario", e.codigoInventario(), e.id()))
            throw new ReglaNegocioException("Ya existe una computadora con el código de inventario " + e.codigoInventario() + ".");
        if (repository.existe("numero_serie", e.numeroSerie(), e.id()))
            throw new ReglaNegocioException("Ya existe una computadora con el número de serie " + e.numeroSerie() + ".");
        if (e.macAddress() != null && repository.existe("mac_address", e.macAddress(), e.id()))
            throw new ReglaNegocioException("Ya existe una computadora con la MAC " + e.macAddress() + ".");

        try {
            if (e.id() == null) repository.insertar(e, usernameActual);
            else repository.actualizar(e);
        } catch (SQLIntegrityConstraintViolationException ex) {
            // Solo los duplicados reales (1062) se explican asi; una clave foranea u otra
            // restriccion sigue su camino y ManejadorErrores la trata como corresponde.
            if (ex.getErrorCode() != MYSQL_DUPLICADO) throw ex;
            // Otro usuario guardo el mismo codigo/serie/MAC justo entre la validacion y el guardado
            throw new ReglaNegocioException(
                    "Otro usuario acaba de registrar una computadora con el mismo código, serie o MAC. Revisa los datos e inténtalo de nuevo.");
        }
    }

   public void darDeBaja(int equipoId) throws Exception {
        Permisos.exigirAdmin();
    if (!repository.darDeBaja(equipoId))
        throw new ReglaNegocioException("La computadora ya está dada de baja.");
     }

   public void recuperar(int equipoId, int estadoFuncionalId) throws Exception {
        Permisos.exigirAdmin();
    Catalogo destino = estadosFuncionales().stream()
            .filter(c -> c.id() == estadoFuncionalId)
            .findFirst()
            .orElseThrow(() -> new ReglaNegocioException("Selecciona un estado válido."));
    if (EstadosFuncionales.categoria(destino.nombre()) == EstadosFuncionales.Categoria.BAJA)
        throw new ReglaNegocioException("Elige un estado distinto de \"Fuera de servicio\".");

    if (!repository.recuperar(equipoId, estadoFuncionalId))
        throw new ReglaNegocioException("La computadora no se puede recuperar: no está dada de baja o ya fue eliminada.");
    }
   
   public void eliminar(int equipoId, String motivo) throws Exception {
    Permisos.exigirAdmin();
    if (motivo == null || !MOTIVOS_ELIMINACION.contains(motivo))
        throw new ReglaNegocioException("Selecciona el motivo: Vendido o Irreparable.");
    if (!repository.eliminar(equipoId, motivo))
        throw new ReglaNegocioException(
                "Solo se puede eliminar una computadora que esté dada de baja y que no haya sido eliminada antes.");
    }
    // ---------- reglas ----------

    private void validar(Equipo e) {
        if (e.codigoInventario() == null) throw new ReglaNegocioException("El código de inventario es obligatorio.");
        if (e.tipoId() <= 0) throw new ReglaNegocioException("Selecciona el tipo de computadora.");
        if (e.marcaId() <= 0) throw new ReglaNegocioException("Selecciona la marca.");
        if (e.modelo() == null) throw new ReglaNegocioException("El modelo es obligatorio.");
        if (e.numeroSerie() == null) throw new ReglaNegocioException("El número de serie es obligatorio.");
        if (e.estadoFisicoId() <= 0) throw new ReglaNegocioException("Selecciona el estado físico.");
        if (e.estadoFuncionalId() <= 0) throw new ReglaNegocioException("Selecciona el estado funcional.");
        if (e.macAddress() != null && !MAC.matcher(e.macAddress()).matches())
            throw new ReglaNegocioException("La MAC debe tener el formato AA:BB:CC:DD:EE:FF.");
        if (e.ipAddress() != null && !IPV4.matcher(e.ipAddress()).matches())
            throw new ReglaNegocioException("La dirección IP debe tener el formato 192.168.1.10.");
        if (e.fechaCompra() != null && e.garantiaHasta() != null && e.garantiaHasta().isBefore(e.fechaCompra()))
            throw new ReglaNegocioException("La garantía no puede vencer antes de la fecha de compra.");
        if (e.fechaLevantamiento() != null && e.fechaLevantamiento().isAfter(LocalDate.now()))
            throw new ReglaNegocioException("La fecha de levantamiento no puede ser futura.");

        // Sede y ubicacion van juntas: no hay ubicacion sin sede ni sede sin ubicacion
        if (e.ubicacion() != null && e.sede() == null)
            throw new ReglaNegocioException("Indica la sede de la ubicación.");
        if (e.sede() != null && e.ubicacion() == null)
            throw new ReglaNegocioException("Indica también la ubicación dentro de la sede.");
        if (e.sede() != null && e.sede().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("La sede no puede pasar de " + MAX_NOMBRE + " caracteres.");
        if (e.ubicacion() != null && e.ubicacion().length() > MAX_NOMBRE)
            throw new ReglaNegocioException("La ubicación no puede pasar de " + MAX_NOMBRE + " caracteres.");

        DatosComputo c = e.computo();
        if (c != null) {
            if (c.ramGb() != null && c.ramGb() <= 0)
                throw new ReglaNegocioException("La RAM debe ser mayor que 0.");
            if (c.capacidadDiscoGb() != null && c.capacidadDiscoGb() <= 0)
                throw new ReglaNegocioException("La capacidad del disco debe ser mayor que 0.");
            if (c.tipoDisco() != null && !TIPOS_DISCO.contains(c.tipoDisco()))
                throw new ReglaNegocioException("El tipo de disco debe ser uno de: " + String.join(", ", TIPOS_DISCO) + ".");
        }
    }

    /** Quita espacios y convierte vacios en null (importante: mac_address es UNIQUE y "" se repetiria). */
    private Equipo normalizar(Equipo e) {
        return new Equipo(e.id(), limpiar(e.codigoInventario()),
                e.tipoId(), e.tipo(), e.marcaId(), e.marca(),
                limpiar(e.modelo()), limpiar(e.numeroSerie()), limpiar(e.hostname()),
                e.macAddress() == null ? null : limpiar(e.macAddress().toUpperCase()),
                limpiar(e.ipAddress()),
                e.ubicacionId(), limpiar(e.ubicacion()), limpiar(e.sede()),
                e.estadoFisicoId(), e.estadoFisico(),
                e.estadoFuncionalId(), e.estadoFuncional(),
                e.requiereAtencion(),
                e.fechaLevantamiento(), e.fechaCompra(), e.garantiaHasta(),
                limpiar(e.accesorios()), limpiar(e.observaciones()),
                e.responsable(), e.departamento(), e.levantadoPor(),
                normalizarComputo(e.computo()));
    }

    /** Si el bloque de computo viene completamente vacio, se trata como "sin datos" (null). */
    private DatosComputo normalizarComputo(DatosComputo c) {
        if (c == null) return null;
        DatosComputo n = new DatosComputo(
                limpiar(c.procesador()), c.ramGb(), limpiar(c.tipoDisco()), c.capacidadDiscoGb(),
                c.soId(), c.so(), limpiar(c.versionSo()), limpiar(c.dominioGrupo()), limpiar(c.antivirus()));
        boolean vacio = n.procesador() == null && n.ramGb() == null && n.tipoDisco() == null
                && n.capacidadDiscoGb() == null && n.soId() == null && n.versionSo() == null
                && n.dominioGrupo() == null && n.antivirus() == null;
        return vacio ? null : n;
    }

    private static String limpiar(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}