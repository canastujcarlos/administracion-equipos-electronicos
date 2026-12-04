package main.java.com.aliprinsa.administracion.gusto.controller;

import java.time.LocalDate;
import java.util.List;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Asignacion;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.repository.AsignacionRepository;
import main.java.com.aliprinsa.administracion.gusto.service.AsignacionService;
import main.java.com.aliprinsa.administracion.gusto.util.ComboBusqueda;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class AsignacionFormController {

    @FXML private Label lblError, lblTitulo, lblEquipo;
    @FXML private ComboBox<Catalogo> cmbEquipo, cmbEmpleado;
    @FXML private DatePicker dpInicio, dpFin;
    @FXML private VBox boxFin;
    @FXML private TextArea txtObservaciones;

    // Mini formulario "Nuevo empleado" (sin cuenta de acceso)
    @FXML private VBox panelNuevoEmpleado;
    @FXML private TextField txtNuevoNombres, txtNuevoApellidos, txtNuevoCorreo;
    @FXML private ComboBox<Catalogo> cmbNuevoDepartamento;

    private ComboBusqueda<Catalogo> busquedaEquipo, busquedaEmpleado;   // combos con búsqueda al escribir
    private final AsignacionService service = new AsignacionService(new AsignacionRepository());
    private boolean guardado = false;
    private boolean ocupado = false;   // evita doble clic mientras hay una operación en curso
    private Asignacion editada = null; // null = alta; con valor = edicion de esa asignacion

    /** Pone el formulario en modo edicion. Se llama justo despues de cargar el FXML. */
    public void setAsignacion(Asignacion a) {
        this.editada = a;
        lblTitulo.setText("Editar asignación");
        lblEquipo.setText("Equipo (no se puede cambiar)");
        dpInicio.setValue(a.fechaInicio());
        txtObservaciones.setText(a.observaciones());
        if (!a.vigente()) {                       // finalizada: tambien se corrige la fecha de fin
            dpFin.setValue(a.fechaFin());
            boxFin.setVisible(true);
            boxFin.setManaged(true);
        }
    }

    /** Cuando ya llegaron los catalogos: deja el equipo y el empleado de la asignacion elegidos. */
    private void prepararEdicion() {
        Catalogo equipo = new Catalogo(editada.equipoId(), editada.codigoEquipo() + " · " + editada.equipo());
        busquedaEquipo.setElementos(List.of(equipo));
        busquedaEquipo.seleccionar(c -> c.id() == equipo.id());
        cmbEquipo.setDisable(true);               // para cambiar de equipo: eliminar y crear otra

        if (!busquedaEmpleado.seleccionar(c -> c.id() == editada.empleadoId())) {
            // por si el empleado ya no figura entre los activos
            busquedaEmpleado.agregar(new Catalogo(editada.empleadoId(), editada.empleado()));
            busquedaEmpleado.seleccionar(c -> c.id() == editada.empleadoId());
        }
        cmbEmpleado.setDisable(!editada.vigente());   // en el historial no se cambia el responsable
        Platform.runLater(() -> ((Stage) lblError.getScene().getWindow()).sizeToScene());
    }

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
        dpInicio.setValue(LocalDate.now());
        busquedaEquipo = new ComboBusqueda<>(cmbEquipo);
        busquedaEmpleado = new ComboBusqueda<>(cmbEmpleado);

        Task<List<List<Catalogo>>> task = new Task<>() {
            @Override protected List<List<Catalogo>> call() throws Exception {
                return List.of(service.equiposDisponibles(), service.empleadosActivos(), service.departamentos());
            }
        };
        task.setOnSucceeded(ev -> {
            busquedaEquipo.setElementos(task.getValue().get(0));
            busquedaEmpleado.setElementos(task.getValue().get(1));
            cmbNuevoDepartamento.setItems(FXCollections.observableArrayList(task.getValue().get(2)));
            if (editada != null) {
                prepararEdicion();
            } else if (task.getValue().get(0).isEmpty()) {
                mostrarError("No hay equipos operativos disponibles para asignar.");
            }
        });
        task.setOnFailed(ev -> mostrarError(mensajeDe(task.getException())));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void guardar() {
        if (ocupado) return;
        
    if (panelNuevoEmpleado.isVisible()) {
    mostrarError("Termina o cancela el nuevo empleado antes de guardar la asignación.");
    return;
    }
        
        lblError.setText("");

        int equipoId = idDe(busquedaEquipo.seleccionado());
        int empleadoId = idDe(busquedaEmpleado.seleccionado());
        LocalDate inicio = dpInicio.getValue();
        String obs = txtObservaciones.getText();
        ocupado = true;

        final LocalDate fin = (editada != null && !editada.vigente()) ? dpFin.getValue() : null;
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                if (editada == null) service.asignar(equipoId, empleadoId, inicio, obs);
                else service.editar(editada, empleadoId, inicio, fin, obs);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            guardado = true;
            ((Stage) lblError.getScene().getWindow()).close();
        });
        task.setOnFailed(ev -> {
            ocupado = false;
            mostrarError(mensajeDe(task.getException()));
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cancelar() {
        ((Stage) lblError.getScene().getWindow()).close();
    }

    // ---------- Nuevo empleado (sin cuenta de acceso) ----------

    @FXML
    private void mostrarNuevoEmpleado() {
        lblError.setText("");
        mostrarPanel(true);
        txtNuevoNombres.requestFocus();
    }

    @FXML
    private void cancelarNuevoEmpleado() {
        limpiarNuevoEmpleado();
        mostrarPanel(false);
    }

    @FXML
    private void crearEmpleado() {
        if (ocupado) return;
        lblError.setText("");

        String nombres = txtNuevoNombres.getText();
        String apellidos = txtNuevoApellidos.getText();
        String correo = txtNuevoCorreo.getText();
        int departamentoId = idDe(cmbNuevoDepartamento);
        ocupado = true;

        Task<Catalogo> task = new Task<>() {
            @Override protected Catalogo call() throws Exception {
                return service.crearEmpleado(nombres, apellidos, correo, departamentoId);
            }
        };
        task.setOnSucceeded(ev -> {
            ocupado = false;
            Catalogo nuevo = task.getValue();
            busquedaEmpleado.agregar(nuevo);
            busquedaEmpleado.seleccionar(c -> c.id() == nuevo.id());   // queda seleccionado para asignar
            limpiarNuevoEmpleado();
            mostrarPanel(false);
        });
        task.setOnFailed(ev -> {
            ocupado = false;
            mostrarError(mensajeDe(task.getException()));
        });
        TareasBD.ejecutar(task);
    }

    private void mostrarPanel(boolean visible) {
        panelNuevoEmpleado.setVisible(visible);
        panelNuevoEmpleado.setManaged(visible);
        // La ventana no crece sola: se reajusta a su contenido
        Platform.runLater(() -> ((Stage) lblError.getScene().getWindow()).sizeToScene());
    }

    private void limpiarNuevoEmpleado() {
        txtNuevoNombres.clear();
        txtNuevoApellidos.clear();
        txtNuevoCorreo.clear();
        cmbNuevoDepartamento.setValue(null);
    }

    // ---------- Utilidades ----------

    private static int idDe(ComboBox<Catalogo> cmb) {
        return cmb.getValue() == null ? 0 : cmb.getValue().id();
    }

    private static int idDe(Catalogo c) {
        return c == null ? 0 : c.id();
    }

    /**
     * Todo error pasa por ManejadorErrores: las reglas de negocio (ReglaNegocioException) salen con
     * su texto; lo inesperado sale con un código y el detalle queda en gusto.log.
     * Se llama UNA sola vez por error (cada llamada genera un código nuevo).
     */
    private static String mensajeDe(Throwable t) {
        return ManejadorErrores.mensajeParaUsuario(t);
    }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
    }
}