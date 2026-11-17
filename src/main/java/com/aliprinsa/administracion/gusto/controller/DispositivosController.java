package main.java.com.aliprinsa.administracion.gusto.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Dispositivo;
import main.java.com.aliprinsa.administracion.gusto.repository.DispositivoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.DispositivoService;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class DispositivosController {

    private static final String FORM_FXML = "/main/resources/view/dispositivo-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<Catalogo> cmbTipo, cmbEstado;
    @FXML private Label lblResultados;
    @FXML private Button btnNuevo, btnEditar, btnAsignar, btnFinalizar, btnBaja, btnEliminar;

    @FXML private TableView<Dispositivo> tabla;
    @FXML private TableColumn<Dispositivo, String> colCodigo, colTipo, colMarca, colModelo, colSerie,
                                                   colUbicacion, colEstado, colResponsable, colGarantia;

    private final DispositivoService service = new DispositivoService(new DispositivoRepository());

    /** Número de la última búsqueda pedida: solo esa puede pintar la tabla. */
    private final AtomicInteger ultimaCarga = new AtomicInteger();

    @FXML
    private void initialize() {
        // Consultor: solo lectura
        if (!Permisos.puedeModificar()) {
            for (Button b : new Button[]{btnNuevo, btnEditar, btnAsignar, btnFinalizar, btnBaja, btnEliminar}) {
                b.setVisible(false);
                b.setManaged(false);
            }
        }
        colCodigo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().codigoInventario()));
        colTipo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().tipo()));
        colMarca.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().marca()));
        colModelo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().modelo()));
        colSerie.setCellValueFactory(c -> new ReadOnlyStringWrapper(nvl(c.getValue().numeroSerie(), "—")));
        colUbicacion.setCellValueFactory(c -> new ReadOnlyStringWrapper(nvl(c.getValue().ubicacion(), "—")));
        colEstado.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().estadoFuncional()));
        colResponsable.setCellValueFactory(c -> new ReadOnlyStringWrapper(nvl(c.getValue().responsable(), "Sin responsable")));
        colGarantia.setCellValueFactory(c -> new ReadOnlyStringWrapper(textoGarantia(c.getValue().garantiaHasta())));

        // Estado como insignia pastel (mismas clases CSS que Equipos)
        colEstado.setCellFactory(col -> new TableCell<>() {
            private final Label badge = new Label();
            @Override protected void updateItem(String estado, boolean empty) {
                super.updateItem(estado, empty);
                if (empty || estado == null) { setGraphic(null); setText(null); return; }
                badge.setText(estado);
                badge.getStyleClass().setAll("badge", claseEstado(estado));
                setGraphic(badge);
                setText(null);
            }
        });

        var sel = tabla.getSelectionModel().selectedItemProperty();
        btnEditar.disableProperty().bind(sel.isNull());
        btnBaja.disableProperty().bind(sel.isNull());
        btnAsignar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Dispositivo s = tabla.getSelectionModel().getSelectedItem();
            return s == null || s.asignado() || categoria(s) != EstadosFuncionales.Categoria.OK;   // solo operativos
        }, sel));
        btnFinalizar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Dispositivo s = tabla.getSelectionModel().getSelectedItem();
            return s == null || !s.asignado();
        }, sel));
        btnEliminar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Dispositivo s = tabla.getSelectionModel().getSelectedItem();
            return s == null || !esBaja(s);                    // solo se elimina lo que ya está de baja
        }, sel));

        // El botón cambia de texto y color según el estado de la fila
        sel.addListener((obs, anterior, s) -> {
            boolean baja = s != null && esBaja(s);
            btnBaja.setText(baja ? "Recuperar" : "Dar de baja");
            btnBaja.getStyleClass().remove("btn-recuperar");
            if (baja) btnBaja.getStyleClass().add("btn-recuperar");
        });

        tabla.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2 && Permisos.puedeModificar()
                    && tabla.getSelectionModel().getSelectedItem() != null) editar();
        });
        txtBuscar.setOnAction(e -> cargar());
        cargarFiltros();
    }

    private void filtrosAutomaticos(boolean activo) {
        EventHandler<ActionEvent> h = activo ? e -> cargar() : null;
        cmbTipo.setOnAction(h);
        cmbEstado.setOnAction(h);
    }

    // ---------- carga de datos ----------

    private void cargarFiltros() {
        Task<List<List<Catalogo>>> task = new Task<>() {
            @Override protected List<List<Catalogo>> call() throws Exception {
                return List.of(service.tipos(), service.estadosFuncionales());
            }
        };
        task.setOnSucceeded(ev -> {
            filtrosAutomaticos(false);
            cmbTipo.setItems(conTodos(task.getValue().get(0)));
            cmbEstado.setItems(conTodos(task.getValue().get(1)));
            cmbTipo.getSelectionModel().selectFirst();
            cmbEstado.getSelectionModel().selectFirst();
            filtrosAutomaticos(true);
            cargar();
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los filtros", task.getException()));
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cargar() {
        final int ticket = ultimaCarga.incrementAndGet();
        String texto = txtBuscar.getText();
        Integer tipo = idDe(cmbTipo);
        Integer estado = idDe(cmbEstado);

        Task<List<Dispositivo>> task = new Task<>() {
            @Override protected List<Dispositivo> call() throws Exception {
                return service.listar(texto, tipo, estado);
            }
        };
        task.setOnSucceeded(ev -> {
            if (ticket != ultimaCarga.get()) return;
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " dispositivo(s)");
        });
        task.setOnFailed(ev -> {
            if (ticket != ultimaCarga.get()) return;
            error("No se pudo cargar el inventario de dispositivos", task.getException());
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void limpiarFiltros() {
        txtBuscar.clear();
        filtrosAutomaticos(false);
        cmbTipo.getSelectionModel().selectFirst();
        cmbEstado.getSelectionModel().selectFirst();
        filtrosAutomaticos(true);
        cargar();
    }

    // ---------- acciones ----------

    @FXML private void nuevo() { abrirFormulario(null); }

    @FXML
    private void editar() {
        Dispositivo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    private void abrirFormulario(Dispositivo dispositivo) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            DispositivoFormController form = loader.getController();
            form.setDispositivo(dispositivo);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(dispositivo == null ? "Nuevo dispositivo" : "Editar dispositivo");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
            error("No se pudo abrir el formulario", ex);
        }
    }

    @FXML
    private void darDeBaja() {
        Dispositivo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;
        if (esBaja(sel)) { recuperar(sel); return; }      // el mismo botón dice "Recuperar"

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "El dispositivo " + sel.codigoInventario() + " pasará a \"Fuera de servicio\" y, si tiene un responsable, "
              + "se cerrará su asignación. El historial se conserva.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Dar de baja dispositivo");
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.darDeBaja(sel.id());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo dar de baja el dispositivo", task.getException()); });
        TareasBD.ejecutar(task);
    }

    private void recuperar(Dispositivo sel) {
        Task<List<Catalogo>> carga = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.estadosFuncionales(); }
        };
        carga.setOnSucceeded(ev -> {
            List<Catalogo> opciones = carga.getValue().stream()
                    .filter(c -> EstadosFuncionales.categoria(c.nombre()) != EstadosFuncionales.Categoria.BAJA).toList();
            if (opciones.isEmpty()) return;
            Catalogo porDefecto = opciones.stream()
                    .filter(c -> EstadosFuncionales.categoria(c.nombre()) == EstadosFuncionales.Categoria.OK)
                    .findFirst().orElse(opciones.get(0));

            ChoiceDialog<Catalogo> dlg = new ChoiceDialog<>(porDefecto, opciones);
            dlg.setTitle("Confirmación");
            dlg.setHeaderText("Recuperar dispositivo " + sel.codigoInventario()
                    + "\nSi tenía responsable, su asignación se restablecerá.");
            dlg.setContentText("Estado al que vuelve:");
            Optional<Catalogo> elegido = dlg.showAndWait();
            if (elegido.isEmpty()) return;

            Task<Void> task = new Task<>() {
                @Override protected Void call() throws Exception {
                    service.recuperar(sel.id(), elegido.get().id());
                    return null;
                }
            };
            task.setOnSucceeded(e2 -> cargar());
            task.setOnFailed(e2 -> { cargar(); error("No se pudo recuperar el dispositivo", task.getException()); });
            TareasBD.ejecutar(task);
        });
        carga.setOnFailed(ev -> error("No se pudieron cargar los estados", carga.getException()));
        TareasBD.ejecutar(carga);
    }

    @FXML
    private void eliminar() {
        Dispositivo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || !esBaja(sel)) return;

        ChoiceDialog<String> dlg = new ChoiceDialog<>("Vendido", DispositivoService.MOTIVOS_ELIMINACION);
        dlg.setTitle("Confirmación");
        dlg.setHeaderText("Eliminar dispositivo " + sel.codigoInventario()
                + "\nDejará de aparecer en el inventario. Su historial se conserva.");
        dlg.setContentText("Motivo:");
        Optional<String> motivo = dlg.showAndWait();
        if (motivo.isEmpty()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar el dispositivo " + sel.codigoInventario() + " por motivo \"" + motivo.get() + "\"?\n\n"
              + "Esta acción no se puede deshacer desde la aplicación.", ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar dispositivo");
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.eliminar(sel.id(), motivo.get());
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar el dispositivo", task.getException()); });
        TareasBD.ejecutar(task);
    }

    // ---------- asignar / finalizar ----------

    @FXML
    private void asignar() {
        Dispositivo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || sel.asignado()) return;

        Task<List<Catalogo>> carga = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.empleadosActivos(); }
        };
        carga.setOnSucceeded(ev -> pedirAsignacion(sel, carga.getValue()));
        carga.setOnFailed(ev -> error("No se pudieron cargar los empleados", carga.getException()));
        TareasBD.ejecutar(carga);
    }

    /** Diálogo simple: si el service rechaza la asignación, el error se ve dentro y el diálogo sigue abierto. */
    private void pedirAsignacion(Dispositivo sel, List<Catalogo> empleados) {
        if (empleados.isEmpty()) {
            error("No hay empleados activos. Créalos primero desde Asignaciones.", null);
            return;
        }
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle("Asignar dispositivo");
        dlg.setHeaderText("Asignar " + sel.tipo() + " " + sel.codigoInventario());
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
            ev.consume();                                   // no cierra hasta que el service acepte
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
        Dispositivo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || !sel.asignado()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se finalizará la asignación de " + sel.codigoInventario() + " a " + sel.responsable()
              + ".\nQuedará sin responsable y el historial se conserva.\n\n¿Continuar?",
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

    // ---------- utilidades ----------

    private static EstadosFuncionales.Categoria categoria(Dispositivo d) {
        return EstadosFuncionales.categoria(d.estadoFuncional());
    }

    private static boolean esBaja(Dispositivo d) {
        return categoria(d) == EstadosFuncionales.Categoria.BAJA;
    }

    private static String claseEstado(String estado) {
        return switch (EstadosFuncionales.categoria(estado)) {
            case OK       -> "badge-ok";
            case FALLA    -> "badge-rep";
            case BAJA     -> "badge-baja";
            case REVISION -> "badge-rev";
            default       -> "badge-otro";
        };
    }

    private static javafx.collections.ObservableList<Catalogo> conTodos(List<Catalogo> items) {
        List<Catalogo> l = new ArrayList<>();
        l.add(new Catalogo(0, "Todos"));
        l.addAll(items);
        return FXCollections.observableArrayList(l);
    }

    private static Integer idDe(ComboBox<Catalogo> cmb) {
        Catalogo c = cmb.getValue();
        return c == null ? null : c.id();
    }

    private static String textoGarantia(LocalDate g) {
        if (g == null) return "—";
        long dias = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), g);
        if (dias < 0) return g + " (vencida)";
        if (dias <= 60) return g + " (" + dias + " d)";
        return g.toString();
    }

    private static String nvl(String s, String def) { return s == null ? def : s; }

    private void error(String mensaje, Throwable t) {
        String detalle = (t == null) ? mensaje : ManejadorErrores.mensajeParaUsuario(t);
        Platform.runLater(() -> {
            Alert a = new Alert(AlertType.ERROR, detalle);
            a.setHeaderText(mensaje);
            a.showAndWait();
        });
    }
}