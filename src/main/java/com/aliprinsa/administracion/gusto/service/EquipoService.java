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
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class EquipoService {

    /** Capacidades de fábrica ofrecidas en el formulario (en GB). */
    public static final List<Integer> OPCIONES_RAM_GB =
            List.of(2, 4, 6, 8, 12, 16, 24, 32, 48, 64, 96, 128, 256);

    public static final List<Integer> OPCIONES_DISCO_GB =
            List.of(64, 120, 128, 240, 250, 256, 320, 480, 500, 512, 750, 960, 1000, 2000, 4000);

    /** Mismos valores que la plantilla de Excel y que el ENUM de equipos_computo.tipo_disco. */
    public static final List<String> TIPOS_DISCO = List.of(
            "SSD SATA", "SSD NVMe", "HDD", "eMMC", "Mixto", "No identificado");

    /** Motivos permitidos al eliminar un equipo. */
    public static final List<String> MOTIVOS_ELIMINACION = List.of("Vendido", "Irreparable");

    /** Sugerencias para Dominio / Grupo de trabajo (el campo sigue siendo editable). */
    public static final List<String> DOMINIOS = List.of(
            "ALIPRINSANET.local", "Grupo de trabajo", "Otro", "Pendiente verificar");

    private static final int MAX_NOMBRE = 100;          // sede y ubicación
    private static final int MAX_CODIGO = 50;           // equipos.codigo_inventario es varchar(50)
    private static final int MAX_TEXTO = 100;           // modelo, serie, hostname, procesador, versión SO, dominio, antivirus (varchar(100))
    private static final int MAX_ACCESORIOS = 500;      // la columna es text; este es un límite razonable
    private static final int MAX_OBSERVACIONES = 1000;  // igual que en Dispositivos
    private static final int MAX_RAM_GB = 4096;
    private static final int MAX_DISCO_GB = 100_000;
    private static final LocalDate FECHA_MINIMA = LocalDate.of(2000, 1, 1);
    /** Codigo de error de MySQL para "Duplicate entry" (clave unica repetida). */
    private static final int MYSQL_DUPLICADO = 1062;

    /** MAC con ":" (AA:BB:CC:DD:EE:FF) o con "-" (AA-BB-CC-DD-EE-FF, como la muestra getmac). Mismo separador en toda la MAC. */
    private static final Pattern MAC = Pattern.compile(
            "^[0-9A-Fa-f]{2}([:-])([0-9A-Fa-f]{2}\\1){4}[0-9A-Fa-f]{2}$");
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

        // ---------- Catálogos editables: marca, sede, ubicación ----------

    @FunctionalInterface
    private interface Accion { void ejecutar() throws Exception; }

    /** Devuelve la marca existente (sin distinguir mayúsculas) o la crea. */
    public Catalogo crearMarca(String nombre) throws Exception {
        Permisos.exigirAdmin();
        String n = limpiar(nombre);
        if (n == null) throw new ReglaNegocioException("Selecciona la marca.");
        largo(n, MAX_NOMBRE, "La marca");
        return repository.obtenerOCrearMarca(n);
    }

    public int contarEquiposPorMarca(int marcaId) throws Exception {
        return repository.contarEquiposPorMarca(marcaId);
    }
    public int contarEquiposPorSede(int sedeId) throws Exception {
        return repository.contarEquiposPorSede(sedeId);
    }
    public int contarEquiposPorUbicacion(int ubicacionId) throws Exception {
        return repository.contarEquiposPorUbicacion(ubicacionId);
    }

    public void eliminarMarca(int marcaId) throws Exception {
        eliminarCatalogo("la marca", () -> repository.eliminarMarca(marcaId));
    }
    public void eliminarSede(int sedeId) throws Exception {
        eliminarCatalogo("la sede", () -> repository.eliminarSede(sedeId));
    }
    public void eliminarUbicacion(int ubicacionId) throws Exception {
        eliminarCatalogo("la ubicación", () -> repository.eliminarUbicacion(ubicacionId));
    }

    /** Si la BD rechaza el borrado por una clave foránea (1451), se traduce a un mensaje claro. */
    private void eliminarCatalogo(String que, Accion accion) throws Exception {
        Permisos.exigirAdmin();
        try {
            accion.ejecutar();
        } catch (SQLIntegrityConstraintViolationException ex) {
            if (ex.getErrorCode() == 1451)
                throw new ReglaNegocioException("No se puede eliminar " + que
                        + ": todavía está en uso en otra parte del sistema.");
            throw ex;
        }
    }
    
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
            throw new ReglaNegocioException("Ya existe una computadora con el código de inventario "
                    + e.codigoInventario() + " (puede estar eliminada).");
        if (repository.existe("numero_serie", e.numeroSerie(), e.id()))
            throw new ReglaNegocioException("Ya existe una computadora con el número de serie "
                    + e.numeroSerie() + " (puede estar eliminada).");
        if (e.macAddress() != null && repository.existe("mac_address", e.macAddress(), e.id()))
            throw new ReglaNegocioException("Ya existe una computadora con la MAC "
                    + e.macAddress() + " (puede estar eliminada).");

        try {
            if (e.id() == null) repository.insertar(e, usernameActual);
            else repository.actualizar(e);
        } catch (SQLIntegrityConstraintViolationException ex) {
            String detalle = ex.getMessage() == null ? "" : ex.getMessage();
            if (ex.getErrorCode() == 1452)   // clave foranea: marca, estado o SO borrado por otro usuario
                throw new ReglaNegocioException(
                        "Alguno de los datos elegidos (marca, estado o sistema operativo) ya no existe. "
                      + "Cierra el formulario, actualiza e inténtalo de nuevo.");
            if (ex.getErrorCode() != MYSQL_DUPLICADO) throw ex;
            // Otro usuario guardo el mismo valor justo entre la validacion y el guardado
            if (detalle.contains("codigo_inventario"))
                throw new ReglaNegocioException("Otro usuario acaba de registrar ese código de inventario. Revisa los datos.");
            if (detalle.contains("numero_serie"))
                throw new ReglaNegocioException("Otro usuario acaba de registrar ese número de serie. Revisa los datos.");
            if (detalle.contains("mac_address"))
                throw new ReglaNegocioException("Otro usuario acaba de registrar esa MAC. Revisa los datos.");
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
        largo(e.codigoInventario(), MAX_CODIGO, "El código de inventario");
        if (e.tipoId() <= 0) throw new ReglaNegocioException("Selecciona el tipo de computadora.");
        if (e.marcaId() <= 0) throw new ReglaNegocioException("Selecciona la marca.");
        if (e.modelo() == null) throw new ReglaNegocioException("El modelo es obligatorio.");
        largo(e.modelo(), MAX_TEXTO, "El modelo");
        if (e.numeroSerie() == null) throw new ReglaNegocioException("El número de serie es obligatorio.");
        largo(e.numeroSerie(), MAX_TEXTO, "El número de serie");
        largo(e.hostname(), MAX_TEXTO, "El hostname");
        if (e.estadoFisicoId() <= 0) throw new ReglaNegocioException("Selecciona el estado físico.");
        if (e.estadoFuncionalId() <= 0) throw new ReglaNegocioException("Selecciona el estado funcional.");
        if (e.macAddress() != null && !MAC.matcher(e.macAddress()).matches())
            throw new ReglaNegocioException(
                    "La MAC debe tener el formato AA:BB:CC:DD:EE:FF o AA-BB-CC-DD-EE-FF.");
        if (e.ipAddress() != null && !IPV4.matcher(e.ipAddress()).matches())
            throw new ReglaNegocioException("La dirección IP debe tener el formato 192.168.1.10.");

        // Fechas
        LocalDate hoy = LocalDate.now();
        if (e.fechaLevantamiento() != null && e.fechaLevantamiento().isBefore(FECHA_MINIMA))
            throw new ReglaNegocioException("La fecha de levantamiento no es válida (revisa el año).");
        if (e.fechaLevantamiento() != null && e.fechaLevantamiento().isAfter(hoy))
            throw new ReglaNegocioException("La fecha de levantamiento no puede ser futura.");

        largo(e.accesorios(), MAX_ACCESORIOS, "Los accesorios");
        largo(e.observaciones(), MAX_OBSERVACIONES, "Las observaciones");

        // Sede y ubicacion van juntas: no hay ubicacion sin sede ni sede sin ubicacion
        if (e.ubicacion() != null && e.sede() == null)
            throw new ReglaNegocioException("Indica la sede de la ubicación.");
        if (e.sede() != null && e.ubicacion() == null)
            throw new ReglaNegocioException("Indica también la ubicación dentro de la sede.");
        largo(e.sede(), MAX_NOMBRE, "La sede");
        largo(e.ubicacion(), MAX_NOMBRE, "La ubicación");

        DatosComputo c = e.computo();
        if (c != null) {
            if (c.ramGb() != null && (c.ramGb() <= 0 || c.ramGb() > MAX_RAM_GB))
                throw new ReglaNegocioException("La RAM debe estar entre 1 y " + MAX_RAM_GB + " GB.");
            if (c.capacidadDiscoGb() != null && (c.capacidadDiscoGb() <= 0 || c.capacidadDiscoGb() > MAX_DISCO_GB))
                throw new ReglaNegocioException("La capacidad del disco debe estar entre 1 y " + MAX_DISCO_GB + " GB.");
            if (c.tipoDisco() != null && !TIPOS_DISCO.contains(c.tipoDisco()))
                throw new ReglaNegocioException("El tipo de disco debe ser uno de: " + String.join(", ", TIPOS_DISCO) + ".");
            largo(c.procesador(), MAX_TEXTO, "El procesador");
            largo(c.versionSo(), MAX_TEXTO, "La versión del sistema operativo");
            largo(c.dominioGrupo(), MAX_TEXTO, "El dominio o grupo de trabajo");
            largo(c.antivirus(), MAX_TEXTO, "El antivirus");
        }
    }

    private static void largo(String valor, int max, String etiqueta) {
        if (valor != null && valor.length() > max)
            throw new ReglaNegocioException(etiqueta + " no puede pasar de " + max + " caracteres.");
    }

    /** Quita espacios y convierte vacios en null (importante: mac_address es UNIQUE y "" se repetiria).
     *  La MAC se guarda tal cual la escribe el usuario (sin cambiar separadores ni mayúsculas). */
    private Equipo normalizar(Equipo e) {
        return new Equipo(e.id(), limpiar(e.codigoInventario()),
                e.tipoId(), e.tipo(), e.marcaId(), e.marca(),
                limpiar(e.modelo()), limpiar(e.numeroSerie()), limpiar(e.hostname()),
                limpiar(e.macAddress()),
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