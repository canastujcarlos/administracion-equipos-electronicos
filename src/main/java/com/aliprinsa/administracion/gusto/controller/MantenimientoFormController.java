package main.java.com.aliprinsa.administracion.gusto.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Mantenimiento;
import main.java.com.aliprinsa.administracion.gusto.repository.MantenimientoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.MantenimientoService;
import main.java.com.aliprinsa.administracion.gusto.util.ComboBusqueda;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class MantenimientoFormController {

    @FXML private Label lblTitulo, lblError;
    @FXML private ComboBox<Catalogo> cmbEquipo, cmbEstadoPost;
    @FXML private ComboBox<String> cmbTipo;
    @FXML private ComboBox<String> cmbEmpleado;   // editable: "Realizado por" es texto libre con sugerencias
    @FXML private DatePicker dpFecha;
    @FXML private TextArea txtDescripcion;

    private final MantenimientoService service = new MantenimientoService(new MantenimientoRepository());
    private ComboBusqueda<Catalogo> busquedaEquipo;   // combo de equipo con búsqueda al escribir
    private final List<String> sugerencias = new ArrayList<>();   // lista completa de "Realizado por"
    private boolean filtrando = false;                            // evita recursión al filtrar
    private Mantenimiento editado;      // null = alta
    private boolean guardado = false;
    private boolean ocupado = false;   // evita doble clic: no hay UNIQUE que frene un mantenimiento duplicado

    private record Datos(List<Catalogo> equipos, List<String> sugerencias,
                         List<Catalogo> estados, String nombreActual) {}

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
        cmbTipo.setItems(FXCollections.observableArrayList(
                MantenimientoService.PREVENTIVO, MantenimientoService.CORRECTIVO));
        cmbTipo.getSelectionModel().selectFirst();
        dpFecha.setValue(LocalDate.now());
        cmbEmpleado.setEditable(true);
        cmbEmpleado.getEditor().textProperty().addListener((obs, ant, txt) -> filtrarSugerencias(txt));
        busquedaEquipo = new ComboBusqueda<>(cmbEquipo);
    }

    /** Llamar justo después de cargar el FXML. null = nuevo mantenimiento. */
    public void setMantenimiento(Mantenimiento m) {
        this.editado = m;
        lblTitulo.setText(m == null ? "Nuevo mantenimiento" : "Editar mantenimiento");
        cargarCatalogos();
    }

    private void cargarCatalogos() {
        String username = SesionActual.getUsername();

        Task<Datos> task = new Task<>() {
            @Override protected Datos call() throws Exception {
                return new Datos(service.equiposMantenibles(), service.sugerenciasRealizadoPor(),
                                 service.estadosFuncionales(), service.nombreEmpleadoDe(username));
            }
        };
        task.setOnSucceeded(ev -> {
            Datos d = task.getValue();

            List<Catalogo> equipos = new ArrayList<>(d.equipos());
            // Al editar, el equipo debe aparecer aunque ya no esté en la lista (p. ej. dado de baja después)
            if (editado != null && equipos.stream().noneMatch(c -> c.id() == editado.equipoId())) {
                equipos.add(0, new Catalogo(editado.equipoId(), editado.codigoEquipo() + " · " + editado.equipo()));
            }
            busquedaEquipo.setElementos(equipos);

            sugerencias.clear();
            sugerencias.addAll(d.sugerencias());
            cmbEmpleado.setItems(FXCollections.observableArrayList(sugerencias));

            List<Catalogo> estados = new ArrayList<>();
            estados.add(new Catalogo(0, "Sin cambios"));
            estados.addAll(d.estados());
            cmbEstadoPost.setItems(FXCollections.observableArrayList(estados));
            cmbEstadoPost.getSelectionModel().selectFirst();

            if (editado != null) {
                llenarCampos(editado);
            } else if (d.nombreActual() != null) {
                cmbEmpleado.setValue(d.nombreActual());
            }
        });
        task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
        TareasBD.ejecutar(task);
    }

    private void llenarCampos(Mantenimiento m) {
        busquedaEquipo.seleccionar(c -> c.id() == m.equipoId());
        cmbEquipo.setDisable(true);                 // el equipo no se cambia al editar
        cmbTipo.setValue(m.tipo());
        dpFecha.setValue(m.fecha());
        cmbEmpleado.setValue(m.realizadoPor());
        txtDescripcion.setText(m.descripcion());
    }

    /** Filtra las sugerencias mientras el usuario escribe; el texto libre sigue permitido. */
    private void filtrarSugerencias(String txt) {
        // ignora cambios hechos por código (setValue al cargar) y evita recursión
        if (filtrando || !cmbEmpleado.getEditor().isFocused()) return;
        if (txt != null && sugerencias.contains(txt)) { cmbEmpleado.hide(); return; }   // acaba de elegir uno

        filtrando = true;
        try {
            String f = txt == null ? "" : txt.trim().toLowerCase();
            List<String> coincidencias = sugerencias.stream()
                    .filter(s -> s.toLowerCase().contains(f)).toList();
            String texto = cmbEmpleado.getEditor().getText();
            cmbEmpleado.setItems(FXCollections.observableArrayList(coincidencias));
            cmbEmpleado.getEditor().setText(texto);
            cmbEmpleado.getEditor().end();
            if (!f.isEmpty() && !coincidencias.isEmpty()) cmbEmpleado.show(); else cmbEmpleado.hide();
        } finally {
            filtrando = false;
        }
    }

    @FXML
    private void guardar() {
        if (ocupado) return;
        lblError.setText("");

        // En un ComboBox editable, getValue() no refleja lo escrito hasta que se confirma:
        // por eso se lee directamente el texto del editor.
        String realizadoPor = cmbEmpleado.getEditor().getText();

        Catalogo equipoElegido = busquedaEquipo.seleccionado();
        Mantenimiento m = new Mantenimiento(
                editado == null ? null : editado.id(),
                equipoElegido == null ? 0 : equipoElegido.id(), null, null,
                dpFecha.getValue(),
                cmbTipo.getValue(),
                txtDescripcion.getText(),
                realizadoPor);
        int estadoPostId = idDe(cmbEstadoPost);
        ocupado = true;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.guardar(m, estadoPostId);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            guardado = true;
            ((Stage) lblError.getScene().getWindow()).close();
        });
        task.setOnFailed(ev -> {
            ocupado = false;
            // Regla de negocio: su texto. Inesperado: código de error y detalle en gusto.log
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cancelar() {
        ((Stage) lblError.getScene().getWindow()).close();
    }

    // ---------- utilidades ----------

    private static int idDe(ComboBox<Catalogo> cmb) {
        return cmb.getValue() == null ? 0 : cmb.getValue().id();
    }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
    }
}