package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.List;
import javafx.application.Platform;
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
import main.java.com.aliprinsa.administracion.gusto.model.Mantenimiento;
import main.java.com.aliprinsa.administracion.gusto.repository.MantenimientoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.MantenimientoService;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;

public class MantenimientosController {

    private static final String FORM_FXML = "/main/resources/view/mantenimiento-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<String> cmbTipo;
    @FXML private Label lblResultados;
    @FXML private Button btnNuevo;
    @FXML private Button btnEditar;
    @FXML private Button btnEliminar;
    @FXML private TableView<Mantenimiento> tabla;
    @FXML private TableColumn<Mantenimiento, String> colFecha, colCodigo, colEquipo, colTipo,
                                                     colDescripcion, colRealizadoPor;

    private final MantenimientoService service = new MantenimientoService(new MantenimientoRepository());

    @FXML
    private void initialize() {
        // Consultor: solo lectura. Se ocultan las acciones que modifican datos.
        if (!Permisos.puedeModificar()) {
            btnNuevo.setVisible(false); btnNuevo.setManaged(false);
            btnEditar.setVisible(false); btnEditar.setManaged(false);
            btnEliminar.setVisible(false); btnEliminar.setManaged(false);
        }

        colFecha.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().fecha().toString()));
        colCodigo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().codigoEquipo()));
        colEquipo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().equipo()));
        colTipo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().tipo()));
        colDescripcion.setCellValueFactory(c -> new ReadOnlyStringWrapper(
        c.getValue().descripcion().replaceAll("\\s+", " ")));   // una sola línea en la tabla
        colDescripcion.setCellFactory(col -> new javafx.scene.control.TableCell<>() {
            @Override
            protected void updateItem(String texto, boolean empty) {
                super.updateItem(texto, empty);
                if (empty || texto == null) {
                    setText(null);
                    setTooltip(null);
                    return;
                }
                setText(texto);
                setTooltip(new javafx.scene.control.Tooltip(texto));
            }
        });
        colRealizadoPor.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().realizadoPor()));

        btnEditar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        btnEliminar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
        tabla.setOnMouseClicked(ev -> { if (ev.getClickCount() == 2 && Permisos.puedeModificar()) editar(); });

        cmbTipo.setItems(FXCollections.observableArrayList(
                "Todos", MantenimientoService.PREVENTIVO, MantenimientoService.CORRECTIVO));
        cmbTipo.getSelectionModel().selectFirst();
        cmbTipo.setOnAction(e -> cargar());
        txtBuscar.setOnAction(e -> cargar());

        cargar();
    }

    @FXML
    private void cargar() {
        String texto = txtBuscar.getText();
        int idx = cmbTipo.getSelectionModel().getSelectedIndex();
        String tipo = idx <= 0 ? null : cmbTipo.getValue();

        Task<List<Mantenimiento>> task = new Task<>() {
            @Override protected List<Mantenimiento> call() throws Exception {
                return service.listar(texto, tipo);
            }
        };
        task.setOnSucceeded(ev -> {
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " mantenimiento(s)");
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los mantenimientos", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void limpiarFiltros() {
        txtBuscar.clear();
        cmbTipo.getSelectionModel().selectFirst();
        cargar();
    }

    @FXML
    private void nuevo() {
        abrirFormulario(null);
    }

    @FXML
    private void editar() {
        Mantenimiento sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    @FXML
    private void eliminar() {
        Mantenimiento sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar el mantenimiento del " + sel.fecha() + " del equipo " + sel.codigoEquipo() + "?\n"
              + "No se puede deshacer y no revierte el estado que haya tenido el equipo.",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar mantenimiento");
        conf.initOwner(tabla.getScene().getWindow());
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.eliminar(sel.id());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar el mantenimiento", task.getException()); });
        TareasBD.ejecutar(task);
    }

    private void abrirFormulario(Mantenimiento mantenimiento) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            MantenimientoFormController form = loader.getController();
            form.setMantenimiento(mantenimiento);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(mantenimiento == null ? "Nuevo mantenimiento" : "Editar mantenimiento");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
            error("No se pudo abrir el formulario", ex);
        }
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