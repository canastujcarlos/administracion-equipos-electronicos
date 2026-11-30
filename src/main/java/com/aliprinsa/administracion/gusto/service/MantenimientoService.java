package main.java.com.aliprinsa.administracion.gusto.service;

import java.time.LocalDate;
import java.util.List;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Mantenimiento;
import main.java.com.aliprinsa.administracion.gusto.repository.MantenimientoRepository;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;

public class MantenimientoService {

    public static final String PREVENTIVO = "Preventivo";
    public static final String CORRECTIVO = "Correctivo";
    private static final int MAX_DESCRIPCION = 1000;   // la columna es text; límite razonable
    private static final int MAX_REALIZADO_POR = 150;  // VARCHAR(150)

    private final MantenimientoRepository repository;

    public MantenimientoService(MantenimientoRepository repository) {
        this.repository = repository;
    }

    public List<Mantenimiento> listar(String texto, String tipo) throws Exception {
        return repository.listar(texto, tipo);
    }

    public List<Catalogo> equiposMantenibles() throws Exception { return repository.equiposMantenibles(); }
    public List<String> sugerenciasRealizadoPor() throws Exception { return repository.sugerenciasRealizadoPor(); }
    public List<Catalogo> estadosFuncionales() throws Exception { return repository.estadosFuncionales(); }
    public String nombreEmpleadoDe(String username) throws Exception { return repository.nombreEmpleadoDe(username); }

    /**
     * Crea (id == null) o actualiza un mantenimiento. Lanza ReglaNegocioException con un
     * mensaje listo para mostrar si algo no cumple las reglas. estadoPostId 0 = sin cambios.
     */
    public void guardar(Mantenimiento in, int estadoPostId) throws Exception {
        Permisos.exigirAdmin();
        Mantenimiento m = normalizar(in);
        validar(m);

        if (m.id() == null) repository.insertar(m, estadoPostId);
        else repository.actualizar(m, estadoPostId);
    }

    public void eliminar(int mantenimientoId) throws Exception {
        Permisos.exigirAdmin();
        if (!repository.eliminar(mantenimientoId))
            throw new ReglaNegocioException("El mantenimiento ya no existe (otro usuario pudo eliminarlo).");
    }

    // ---------- reglas ----------

    private void validar(Mantenimiento m) {
        if (m.equipoId() <= 0) throw new ReglaNegocioException("Selecciona el equipo.");
        if (m.fecha() == null) throw new ReglaNegocioException("La fecha es obligatoria.");
        if (m.fecha().isAfter(LocalDate.now()))
            throw new ReglaNegocioException("La fecha no puede ser futura.");
        if (!PREVENTIVO.equals(m.tipo()) && !CORRECTIVO.equals(m.tipo()))
            throw new ReglaNegocioException("Selecciona el tipo de mantenimiento.");
        if (m.descripcion() == null) throw new ReglaNegocioException("La descripción es obligatoria.");
        if (m.descripcion().length() > MAX_DESCRIPCION)
            throw new ReglaNegocioException("La descripción no puede pasar de " + MAX_DESCRIPCION + " caracteres.");
        if (m.realizadoPor() == null)
            throw new ReglaNegocioException("Escribe quién realizó el mantenimiento.");
        if (m.realizadoPor().length() > MAX_REALIZADO_POR)
            throw new ReglaNegocioException("\"Realizado por\" no puede pasar de " + MAX_REALIZADO_POR + " caracteres.");
    }

    private Mantenimiento normalizar(Mantenimiento m) {
        String desc = (m.descripcion() == null || m.descripcion().isBlank()) ? null : m.descripcion().trim();
        // Espacios repetidos o al borde se limpian para que no se dupliquen nombres en las sugerencias
        String quien = (m.realizadoPor() == null || m.realizadoPor().isBlank())
                ? null : m.realizadoPor().trim().replaceAll("\\s+", " ");
        return new Mantenimiento(m.id(), m.equipoId(), m.codigoEquipo(), m.equipo(),
                m.fecha(), m.tipo(), desc, quien);
    }
}