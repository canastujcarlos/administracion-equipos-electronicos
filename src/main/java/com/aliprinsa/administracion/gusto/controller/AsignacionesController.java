package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.List;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.model.Asignacion;
import main.java.com.aliprinsa.administracion.gusto.repository.AsignacionRepository;
import main.java.com.aliprinsa.administracion.gusto.service.AsignacionService;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.TooltipUtil;


public class AsignacionesController {

    private static final String FORM_FXML = "/main/resources/view/asignacion-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<String> cmbEstado;
    @FXML private Label lblResultados;
    @FXML private Button btnNuevo;
    @FXML private Button btnFinalizar;
    @FXML private Button btnEditar;
    @FXML private Button btnEliminar;

    @FXML private TableView<Asignacion> tabla;
    @FXML private TableColumn<Asignacion, String> colCodigo, colEquipo, colEmpleado, colDepartamento,
                                                  colInicio, colFin, colEstado;

    private final AsignacionService service = new AsignacionService(new AsignacionRepository());

    @FXML
    private void initialize() {
        // Consultor: solo lectura. Se ocultan las acciones que modifican datos.
        if (!Permisos.puedeModificar()) {
            btnNuevo.setVisible(false); btnNuevo.setManaged(false);
            btnFinalizar.setVisible(false); btnFinalizar.setManaged(false);
            btnEditar.setVisible(false); btnEditar.setManaged(false);
            btnEliminar.setVisible(false); btnEliminar.setManaged(false);
        }
        colCodigo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().codigoEquipo()));
        colEquipo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipo()));
        colEmpleado.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().empleado()));
        colDepartamento.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().departamento()));
        colInicio.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().fechaInicio().toString()));
        colFin.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().fechaFin() == null ? "—" : c.getValue().fechaFin().toString()));
        colEstado.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().vigente() ? "Vigente" : "Finalizada"));
        
        
        // Tooltip automático solo cuando el texto no cabe en la columna
        TooltipUtil.aplicarTooltipSiTruncado(colEquipo);
        TooltipUtil.aplicarTooltipSiTruncado(colEmpleado);
        TooltipUtil.aplicarTooltipSiTruncado(colDepartamento);

        // Finalizar solo con una fila vigente seleccionada
        btnFinalizar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Asignacion s = tabla.getSelectionModel().getSelectedItem();
            return s == null || !s.vigente();
        }, tabla.getSelectionModel().selectedItemProperty()));

        // Editar necesita una fila seleccionada (las reglas finas las valida el service)
        btnEditar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());

        // Eliminar solo con una fila FINALIZADA: una asignación vigente primero se finaliza
        btnEliminar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Asignacion s = tabla.getSelectionModel().getSelectedItem();
            return s == null || s.vigente();
        }, tabla.getSelectionModel().selectedItemProperty()));

        // Doble clic = editar
        tabla.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2 && Permisos.puedeModificar()
                    && tabla.getSelectionModel().getSelectedItem() != null) editar();
        });

        cmbEstado.setItems(FXCollections.observableArrayList("Todas", "Vigentes", "Finalizadas"));
        cmbEstado.getSelectionModel().selectFirst();
        cmbEstado.setOnAction(e -> cargar());
        txtBuscar.setOnAction(e -> cargar());

        cargar();
    }

    @FXML
    private void cargar() {
        String texto = txtBuscar.getText();
        int idx = cmbEstado.getSelectionModel().getSelectedIndex();
        Boolean vigente = idx == 1 ? Boolean.TRUE : idx == 2 ? Boolean.FALSE : null;

        Task<List<Asignacion>> task = new Task<>() {
            @Override protected List<Asignacion> call() throws Exception {
                return service.listar(texto, vigente);
            }
        };
        task.setOnSucceeded(ev -> {
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " asignación(es)");
        });
        task.setOnFailed(ev -> error("No se pudieron cargar las asignaciones", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void limpiarFiltros() {
        txtBuscar.clear();
        cmbEstado.getSelectionModel().selectFirst();
        cargar();
    }

    @FXML
    private void nueva() {
        abrirFormulario(null);
    }

    @FXML
    private void editar() {
        Asignacion sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    @FXML
    private void eliminar() {
        Asignacion sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || sel.vigente()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se eliminará la asignación de " + sel.codigoEquipo() + " a " + sel.empleado()
              + " (inicio " + sel.fechaInicio() + ").\n\n"
              + "Úsalo solo si fue un error de captura: desaparece del historial y no se puede deshacer.\n"
              + "Si el empleado simplemente devolvió el equipo, usa \"Finalizar asignación\".\n\n¿Eliminar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar asignación");
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.eliminar(sel);
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar la asignación", task.getException()); });
        TareasBD.ejecutar(task);
    }

    private void abrirFormulario(Asignacion asignacion) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            AsignacionFormController form = loader.getController();
            if (asignacion != null) form.setAsignacion(asignacion);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(asignacion == null ? "Nueva asignación" : "Editar asignación");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
            error("No se pudo abrir el formulario", ex);
        }
    }

    @FXML
    private void finalizar() {
        Asignacion sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || !sel.vigente()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se finalizará la asignación de " + sel.codigoEquipo() + " a " + sel.empleado()
              + ".\nEl equipo quedará sin responsable y el historial se conserva.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Finalizar asignación");
        estilizar(conf, false);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.finalizar(sel.id());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> error("No se pudo finalizar la asignación", task.getException()));
        TareasBD.ejecutar(task);
    }

        private void error(String mensaje, Throwable t) {
        String detalle = (t == null) ? mensaje : ManejadorErrores.mensajeParaUsuario(t);
        Platform.runLater(() -> {
            Alert a = new Alert(AlertType.ERROR, detalle);
            a.setHeaderText(mensaje);
            estilizar(a, false);
            a.showAndWait();
        });
    }

    /** Estilo de la app para cualquier Dialog/Alert: fondo, botón principal naranja
     *  (o rosa/rojo si peligro=true) y secundario azul. */
    private void estilizar(Dialog<?> d, boolean peligro) {
        var pane = d.getDialogPane();
        if (d.getOwner() == null) d.initOwner(tabla.getScene().getWindow());
        pane.getStylesheets().add(getClass().getResource(CSS).toExternalForm());
        pane.getStyleClass().add("form-dialog");
        d.setGraphic(null);                               // quita el icono azul de "?"
        for (ButtonType t : pane.getButtonTypes()) {
            Button b = (Button) pane.lookupButton(t);
            if (b == null) continue;
            boolean secundario = t == ButtonType.NO || t.getButtonData().isCancelButton();
            b.getStyleClass().add(secundario ? "btn-secundario" : (peligro ? "btn-peligro" : "btn-primario"));
        }
    }
}