package main.java.com.aliprinsa.administracion.gusto.controller;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.TelefonoService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class TelefonosController {

    private static final String FORM_FXML = "/main/resources/view/telefono-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<String> cmbEstado;
    @FXML private Label lblResultados;
    @FXML private Button btnNuevo, btnEditar, btnAsignar, btnFinalizar, btnEliminar;

    @FXML private TableView<Telefono> tabla;
    @FXML private TableColumn<Telefono, String> colImei, colMarca, colNumero, colCapacidad, colAsignado, colDesde;

    private final TelefonoService service = new TelefonoService(new TelefonoRepository());

    @FXML
    private void initialize() {
        // Consultor: solo lectura
        if (!Permisos.puedeModificar()) {
            for (Button b : new Button[]{btnNuevo, btnEditar, btnAsignar, btnFinalizar, btnEliminar}) {
                b.setVisible(false);
                b.setManaged(false);
            }
        }
        colImei.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().imei()));
        colMarca.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().marca()));
        colNumero.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().numero() == null ? "—" : c.getValue().numero()));
        colCapacidad.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().capacidadGb() + " GB"));
        colAsignado.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().empleado() == null ? "Disponible" : c.getValue().empleado()));
        colDesde.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().fechaAsignacion() == null ? "—" : c.getValue().fechaAsignacion().toString()));

        var sel = tabla.getSelectionModel().selectedItemProperty();
        btnEditar.disableProperty().bind(sel.isNull());
        btnEliminar.disableProperty().bind(sel.isNull());
        btnAsignar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Telefono s = tabla.getSelectionModel().getSelectedItem();
            return s == null || s.asignado();
        }, sel));
        btnFinalizar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Telefono s = tabla.getSelectionModel().getSelectedItem();
            return s == null || !s.asignado();
        }, sel));

        tabla.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2 && Permisos.puedeModificar()
                    && tabla.getSelectionModel().getSelectedItem() != null) editar();
        });

        cmbEstado.setItems(FXCollections.observableArrayList("Todos", "Asignados", "Disponibles"));
        cmbEstado.getSelectionModel().selectFirst();
        cmbEstado.setOnAction(e -> cargar());
        txtBuscar.setOnAction(e -> cargar());

        cargar();
    }

    @FXML
    private void cargar() {
        String texto = txtBuscar.getText();
        int idx = cmbEstado.getSelectionModel().getSelectedIndex();
        Boolean asignado = idx == 1 ? Boolean.TRUE : idx == 2 ? Boolean.FALSE : null;

        Task<List<Telefono>> task = new Task<>() {
            @Override protected List<Telefono> call() throws Exception {
                return service.listar(texto, asignado);
            }
        };
        task.setOnSucceeded(ev -> {
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " teléfono(s)");
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los teléfonos", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void limpiarFiltros() {
        txtBuscar.clear();
        cmbEstado.getSelectionModel().selectFirst();
        cargar();
    }

    @FXML private void nuevo() { abrirFormulario(null); }

    @FXML
    private void editar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    private void abrirFormulario(Telefono telefono) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            TelefonoFormController form = loader.getController();
            if (telefono != null) form.setTelefono(telefono);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(telefono == null ? "Nuevo teléfono" : "Editar teléfono");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
            error("No se pudo abrir el formulario", ex);
        }
    }

    // ---------- asignar ----------

    @FXML
    private void asignar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || sel.asignado()) return;

        Task<List<Catalogo>> carga = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.empleadosActivos(); }
        };
        carga.setOnSucceeded(ev -> pedirAsignacion(sel, carga.getValue()));
        carga.setOnFailed(ev -> error("No se pudieron cargar los empleados", carga.getException()));
        TareasBD.ejecutar(carga);
    }

    /** Diálogo simple. Si el service rechaza la asignación, el error se ve dentro y el diálogo sigue abierto. */
    private void pedirAsignacion(Telefono sel, List<Catalogo> empleados) {
        if (empleados.isEmpty()) {
            error("No hay empleados activos. Créalos primero desde Asignaciones.", null);
            return;
        }
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle("Asignar teléfono");
        dlg.setHeaderText("Asignar " + sel.marca() + " · IMEI " + sel.imei());
        dlg.initOwner(tabla.getScene().getWindow());
        dlg.getDialogPane().getStylesheets().add(getClass().getResource(CSS).toExternalForm());

        ComboBox<Catalogo> cmbEmp = new ComboBox<>(FXCollections.observableArrayList(empleados));
        cmbEmp.setPromptText("Selecciona un empleado");
        cmbEmp.setMaxWidth(Double.MAX_VALUE);
        DatePicker dpInicio = new DatePicker(LocalDate.now());
        dpInicio.setMaxWidth(Double.MAX_VALUE);
        TextArea txtObs = new TextArea();
        txtObs.setPrefRowCount(3);
        txtObs.setWrapText(true);
        Label lblErr = new Label();
        lblErr.getStyleClass().add("error-label");
        lblErr.setWrapText(true);
        lblErr.setMaxWidth(380);

        GridPane g = new GridPane();
        g.setHgap(10);
        g.setVgap(10);
        g.addRow(0, new Label("Empleado *"), cmbEmp);
        g.addRow(1, new Label("Fecha de inicio *"), dpInicio);
        g.addRow(2, new Label("Observaciones"), txtObs);
        g.add(lblErr, 0, 3, 2, 1);
        dlg.getDialogPane().setContent(g);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        final boolean[] ocupado = {false};
        final boolean[] guardado = {false};
        Button ok = (Button) dlg.getDialogPane().lookupButton(ButtonType.OK);
        ok.addEventFilter(ActionEvent.ACTION, ev -> {
            ev.consume();                                  // no cierra hasta que el service acepte
            if (ocupado[0]) return;
            lblErr.setText("");
            int empleadoId = cmbEmp.getValue() == null ? 0 : cmbEmp.getValue().id();
            LocalDate inicio = dpInicio.getValue();
            String obs = txtObs.getText();
            ocupado[0] = true;

            Task<Void> t = new Task<>() {
                @Override protected Void call() throws Exception {
                    service.asignar(sel.id(), empleadoId, inicio, obs);
                    return null;
                }
            };
            t.setOnSucceeded(e -> { guardado[0] = true; dlg.setResult(ButtonType.OK); });
            t.setOnFailed(e -> {
                ocupado[0] = false;
                lblErr.setText(ManejadorErrores.mensajeParaUsuario(t.getException()));
                dlg.getDialogPane().getScene().getWindow().sizeToScene();
            });
            TareasBD.ejecutar(t);
        });

        dlg.showAndWait();
        if (guardado[0]) cargar();
    }

    @FXML
    private void finalizar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || !sel.asignado()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se finalizará la asignación del teléfono " + sel.imei() + " a " + sel.empleado()
              + ".\nQuedará disponible y el historial se conserva.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Finalizar asignación");
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.finalizar(sel.asignacionId());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo finalizar la asignación", task.getException()); });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void eliminar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;

        TextInputDialog pide = new TextInputDialog();
        pide.setTitle("Eliminar teléfono");
        pide.setHeaderText("Eliminar " + sel.marca() + " · IMEI " + sel.imei());
        pide.setContentText("Motivo:");
        Optional<String> motivo = pide.showAndWait();
        if (motivo.isEmpty()) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.eliminar(sel, motivo.get());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar el teléfono", task.getException()); });
        TareasBD.ejecutar(task);
    }

    private void error(String mensaje, Throwable t) {
        String detalle = (t == null) ? mensaje : ManejadorErrores.mensajeParaUsuario(t);
        Platform.runLater(() -> {
            Alert a = new Alert(AlertType.ERROR, detalle);
            a.setHeaderText(mensaje);
            a.showAndWait();
        });
    }
}