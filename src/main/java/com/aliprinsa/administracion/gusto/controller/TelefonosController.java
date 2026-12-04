package main.java.com.aliprinsa.administracion.gusto.controller;

import java.io.File;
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
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.ImportacionTelefonos;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.ImportacionTelefonosService;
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
    @FXML private Button btnNuevo, btnImportar, btnRevertir, btnEditar, btnAsignar, btnFinalizar, btnRenovar, btnEliminar;

    @FXML private TableView<Telefono> tabla;
    @FXML private TableColumn<Telefono, String> colNumero, colSim, colProyecto, colResponsable,
            colMarca, colImei, colCapacidad, colDesde, colRenovacion;

    private final TelefonoRepository repository = new TelefonoRepository();
    private final TelefonoService service = new TelefonoService(repository);
    private final ImportacionTelefonosService importador = new ImportacionTelefonosService(repository);

    @FXML
    private void initialize() {
        // Consultor: solo lectura
        if (!Permisos.puedeModificar()) {
            for (Button b : new Button[]{btnNuevo, btnImportar, btnRevertir, btnEditar, btnAsignar, btnFinalizar, btnRenovar, btnEliminar}) {
                b.setVisible(false);
                b.setManaged(false);
            }
        }
        colNumero.setCellValueFactory(c -> new ReadOnlyStringWrapper(v(c.getValue().numero())));
        colSim.setCellValueFactory(c -> new ReadOnlyStringWrapper(v(c.getValue().sim())));
        colSim.setCellFactory(col -> celdaConTooltip());
        colProyecto.setCellValueFactory(c -> new ReadOnlyStringWrapper(v(c.getValue().proyecto())));
        colResponsable.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().responsableMostrado() == null ? "S/ASIGNAR" : c.getValue().responsableMostrado()));
        colResponsable.setCellFactory(col -> celdaConTooltip());
        colMarca.setCellValueFactory(c -> new ReadOnlyStringWrapper(v(c.getValue().marca())));
        colImei.setCellValueFactory(c -> new ReadOnlyStringWrapper(v(c.getValue().imei())));
        colCapacidad.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().capacidadGb() == null ? "—" : c.getValue().capacidadGb() + " GB"));
        colDesde.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().fechaAsignacion() == null ? "—" : c.getValue().fechaAsignacion().toString()));
        colRenovacion.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                c.getValue().renovacion() == null ? "—" : c.getValue().renovacion().toString()));
        colRenovacion.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String texto, boolean vacio) {
                super.updateItem(texto, vacio);
                if (vacio || texto == null) { setText(null); setStyle(""); return; }
                setText(texto);
                boolean vencida = !"—".equals(texto) && LocalDate.parse(texto).isBefore(LocalDate.now());
                setStyle(vencida ? "-fx-text-fill: #c0392b; -fx-font-weight: bold;" : "");
            }
        });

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
        btnRenovar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
            Telefono s = tabla.getSelectionModel().getSelectedItem();
            return s == null || !s.asignado();
        }, sel));

        tabla.setOnMouseClicked(ev -> {
            if (ev.getClickCount() == 2 && Permisos.puedeModificar()
                    && tabla.getSelectionModel().getSelectedItem() != null) editar();
        });

        cmbEstado.setItems(FXCollections.observableArrayList("Todos", "Asignados", "S/ASIGNAR"));
        cmbEstado.getSelectionModel().selectFirst();
        cmbEstado.setOnAction(e -> cargar());
        txtBuscar.setOnAction(e -> cargar());

        cargar();
    }

    private static String v(String s) { return s == null ? "—" : s; }

    /** Celda genérica con tooltip: muestra el texto completo al pasar el mouse, aunque la columna lo corte. */
    private static TableCell<Telefono, String> celdaConTooltip() {
        return new TableCell<>() {
            @Override protected void updateItem(String texto, boolean vacio) {
                super.updateItem(texto, vacio);
                if (vacio || texto == null) { setText(null); setTooltip(null); return; }
                setText(texto);
                setTooltip(new javafx.scene.control.Tooltip(texto));
            }
        };
    }

    /** Cómo nombrar un teléfono en los mensajes: número, si no SIM, si no IMEI. */
    private static String etiqueta(Telefono t) {
        if (t.numero() != null) return t.numero();
        if (t.sim() != null) return "SIM " + t.sim();
        return "IMEI " + t.imei();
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

    // ---------- importar desde Excel ----------

    @FXML
    private void importar() {
        FileChooser fc = new FileChooser();
        fc.setTitle("Importar teléfonos desde Excel");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel (*.xlsx)", "*.xlsx"));
        File archivo = fc.showOpenDialog(tabla.getScene().getWindow());
        if (archivo == null) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se leerán las columnas telefono, sim, Responsable y Proyecto de la primera hoja de:\n"
              + archivo.getName() + "\n\n"
              + "Los teléfonos nuevos se crean; si el número ya existe, se actualizan su SIM, proyecto y responsable.\n"
              + "Si el archivo tiene algún error no se guarda nada.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Importar teléfonos");
        estilizar(conf, false);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        btnImportar.setDisable(true);
        Task<ImportacionTelefonos.Resultado> task = new Task<>() {
            @Override protected ImportacionTelefonos.Resultado call() throws Exception {
                return importador.importar(archivo);
            }
        };
        task.setOnSucceeded(ev -> {
            btnImportar.setDisable(false);
            mostrarResultado(task.getValue());
            cargar();
        });
        task.setOnFailed(ev -> {
            btnImportar.setDisable(false);
            error("No se pudo importar el archivo", task.getException());
        });
        TareasBD.ejecutar(task);
    }

    private void mostrarResultado(ImportacionTelefonos.Resultado r) {
        if (r.conErrores()) {
            Alert a = new Alert(AlertType.ERROR, "Corrige el Excel y vuelve a importar. No se guardó ningún cambio.");
            a.setHeaderText("El archivo tiene " + r.errores().size() + " problema(s)");
            TextArea detalle = new TextArea(String.join("\n", r.errores()));
            detalle.setEditable(false);
            detalle.setPrefRowCount(12);
            a.getDialogPane().setExpandableContent(detalle);
            a.getDialogPane().setExpanded(true);
            estilizar(a, false);
            a.showAndWait();
        } else {
            Alert a = new Alert(AlertType.INFORMATION,
                    r.creados() + " teléfono(s) nuevo(s) y " + r.actualizados() + " actualizado(s).");
            a.setHeaderText("Importación terminada");
            estilizar(a, false);
            a.showAndWait();
        }
    }

    // ---------- revertir importación ----------

    @FXML
    private void revertirImportacion() {
        Task<List<ImportacionTelefonos.LoteImportacion>> carga = new Task<>() {
            @Override protected List<ImportacionTelefonos.LoteImportacion> call() throws Exception {
                return importador.listarLotes();
            }
        };
        carga.setOnSucceeded(ev -> elegirLoteARevertir(carga.getValue()));
        carga.setOnFailed(ev -> error("No se pudo cargar el historial de importaciones", carga.getException()));
        TareasBD.ejecutar(carga);
    }

    private void elegirLoteARevertir(List<ImportacionTelefonos.LoteImportacion> lotes) {
        List<ImportacionTelefonos.LoteImportacion> pendientes = lotes.stream().filter(l -> !l.revertido()).toList();
        if (pendientes.isEmpty()) {
            error("No hay importaciones para revertir (o ya fueron revertidas).", null);
            return;
        }
        ChoiceDialog<ImportacionTelefonos.LoteImportacion> dlg = new ChoiceDialog<>(pendientes.get(0), pendientes);
        dlg.setTitle("Revertir importación");
        dlg.setHeaderText("Elige la importación a revertir");
        dlg.setContentText("Importación:");
        estilizar(dlg, false);
        Optional<ImportacionTelefonos.LoteImportacion> sel = dlg.showAndWait();
        if (sel.isEmpty()) return;
        ImportacionTelefonos.LoteImportacion lote = sel.get();

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se deshará la importación del " + lote.fechaHora() + " (" + lote.creados() + " creado(s) y "
              + lote.actualizados() + " actualizado(s)).\n\n"
              + "Los teléfonos creados en esa importación se eliminarán (si no tienen historial de asignación) "
              + "y los que se actualizaron recuperarán su SIM, proyecto y responsable anteriores.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Revertir importación");
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<ImportacionTelefonos.ResultadoReversion> task = new Task<>() {
            @Override protected ImportacionTelefonos.ResultadoReversion call() throws Exception {
                return importador.revertir(lote.id(), false);
            }
        };
        task.setOnSucceeded(ev -> {
            ImportacionTelefonos.ResultadoReversion r = task.getValue();
            if (r.conErrores()) {
                preguntarForzar(lote, r);
            } else {
                mostrarResultadoReversion(r);
                cargar();
            }
        });
        task.setOnFailed(ev -> error("No se pudo revertir la importación", task.getException()));
        TareasBD.ejecutar(task);
    }

    private void preguntarForzar(ImportacionTelefonos.LoteImportacion lote, ImportacionTelefonos.ResultadoReversion r) {
        Alert conf = new Alert(AlertType.CONFIRMATION,
                String.join("\n", r.errores()) + "\n\n"
              + "Si continúas, también se borrará el historial de asignación de esos teléfonos (no se puede deshacer).\n\n"
              + "¿Forzar la reversión de todos modos?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Algunos teléfonos tienen historial de asignación");
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<ImportacionTelefonos.ResultadoReversion> task = new Task<>() {
            @Override protected ImportacionTelefonos.ResultadoReversion call() throws Exception {
                return importador.revertir(lote.id(), true);
            }
        };
        task.setOnSucceeded(ev -> { mostrarResultadoReversion(task.getValue()); cargar(); });
        task.setOnFailed(ev -> error("No se pudo revertir la importación", task.getException()));
        TareasBD.ejecutar(task);
    }

    private void mostrarResultadoReversion(ImportacionTelefonos.ResultadoReversion r) {
        if (r.conErrores()) {
            Alert a = new Alert(AlertType.ERROR, "No se revirtió nada.");
            a.setHeaderText("No se pudo revertir: " + r.errores().size() + " problema(s)");
            TextArea detalle = new TextArea(String.join("\n", r.errores()));
            detalle.setEditable(false);
            detalle.setPrefRowCount(8);
            a.getDialogPane().setExpandableContent(detalle);
            a.getDialogPane().setExpanded(true);
            estilizar(a, false);
            a.showAndWait();
        } else {
            Alert a = new Alert(AlertType.INFORMATION,
                    r.eliminados() + " teléfono(s) eliminado(s) y " + r.restaurados() + " restaurado(s) a su estado anterior.");
            a.setHeaderText("Importación revertida");
            estilizar(a, false);
            a.showAndWait();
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

    /** Diálogo. El combo trae los empleados para elegir rápido, pero también acepta texto libre
     *  (gente de otras empresas) sin crear nada en el catálogo de empleados. */
    private void pedirAsignacion(Telefono sel, List<Catalogo> empleados) {
        Dialog<ButtonType> dlg = new Dialog<>();
        dlg.setTitle("Asignar teléfono");
        dlg.setHeaderText("Asignar teléfono " + etiqueta(sel) + " a un responsable");
        dlg.initOwner(tabla.getScene().getWindow());
        dlg.getDialogPane().getStylesheets().add(getClass().getResource(CSS).toExternalForm());
        dlg.getDialogPane().getStyleClass().add("form-dialog");

        ComboBox<String> cmbResp = new ComboBox<>(FXCollections.observableArrayList(
                empleados.stream().map(Catalogo::nombre).toList()));
        cmbResp.setEditable(true);
        cmbResp.setPromptText("Escribe el nombre o elige uno de la empresa");
        cmbResp.setMaxWidth(Double.MAX_VALUE);
        // Si el teléfono trae un responsable importado desde el Excel (texto libre, sin asignación aún)
        // se precarga en el campo para no volver a escribirlo. No se agrega a los ítems del combo,
        // así no aparece como sugerencia al asignar otro teléfono.
        if (sel.responsable() != null && !sel.responsable().isBlank()) {
            cmbResp.getEditor().setText(sel.responsable());
        }
        DatePicker dpInicio = new DatePicker(LocalDate.now());
        dpInicio.setMaxWidth(Double.MAX_VALUE);
        TextArea txtObs = new TextArea();
        txtObs.setPrefRowCount(3);
        txtObs.setWrapText(true);
        Label lblEmp = new Label("Responsable *");
        lblEmp.getStyleClass().add("campo-label");
        Label lblFecha = new Label("Fecha de inicio *");
        lblFecha.getStyleClass().add("campo-label");
        Label lblObs = new Label("Observaciones");
        lblObs.getStyleClass().add("campo-label");
        Label lblAyuda = new Label("Si la persona es de otra empresa, escribe su nombre tal cual.");
        lblAyuda.setStyle("-fx-text-fill: #5b7a9d; -fx-font-size: 11px;");
        lblAyuda.setWrapText(true);
        Label lblErr = new Label();
        lblErr.getStyleClass().add("error-label");
        lblErr.setWrapText(true);
        lblErr.setMaxWidth(380);

        GridPane g = new GridPane();
        g.setHgap(10);
        g.setVgap(8);
        g.getStyleClass().add("form-scroll");
        g.addRow(0, lblEmp, cmbResp);
        g.add(lblAyuda, 1, 1);
        g.addRow(2, lblFecha, dpInicio);
        g.addRow(3, lblObs, txtObs);
        g.add(lblErr, 0, 4, 2, 1);
        dlg.getDialogPane().setContent(g);
        dlg.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        final boolean[] ocupado = {false};
        final boolean[] guardado = {false};
        Button ok = (Button) dlg.getDialogPane().lookupButton(ButtonType.OK);
        ok.getStyleClass().add("btn-primario");
        Button cancelar = (Button) dlg.getDialogPane().lookupButton(ButtonType.CANCEL);
        cancelar.getStyleClass().add("btn-secundario");
        ok.addEventFilter(ActionEvent.ACTION, ev -> {
            ev.consume();                                  // no cierra hasta que el service acepte
            if (ocupado[0]) return;
            lblErr.setText("");
            String texto = cmbResp.getEditor().getText();
            String textoLimpio = texto == null ? "" : texto.trim();
            Integer empleadoId = empleados.stream()
                    .filter(e -> e.nombre().equalsIgnoreCase(textoLimpio))
                    .map(Catalogo::id).findFirst().orElse(null);
            String nombreLibre = empleadoId != null ? null : textoLimpio;
            LocalDate inicio = dpInicio.getValue();
            String obs = txtObs.getText();
            ocupado[0] = true;

            Task<Void> t = new Task<>() {
                @Override protected Void call() throws Exception {
                    service.asignar(sel.id(), empleadoId, nombreLibre, inicio, obs);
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
                "Se finalizará la asignación del teléfono " + etiqueta(sel) + " a " + sel.empleado()
              + ".\nQuedará sin asignar y el historial se conserva.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Finalizar asignación");
        estilizar(conf, false);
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
    private void renovar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null || !sel.asignado()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "Se renovará la asignación del teléfono " + etiqueta(sel) + " a " + sel.empleado()
              + " a partir de hoy.\nLa fecha de renovación se recalculará a 2 años desde hoy.\n\n¿Continuar?",
                ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Renovar asignación");
        estilizar(conf, false);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.renovar(sel);
                return null;
            }
        };
        task.setOnSucceeded(ev -> cargar());
        task.setOnFailed(ev -> { cargar(); error("No se pudo renovar la asignación", task.getException()); });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void eliminar() {
        Telefono sel = tabla.getSelectionModel().getSelectedItem();
        if (sel == null) return;

        ChoiceDialog<String> dlg = new ChoiceDialog<>("Vendido", TelefonoService.MOTIVOS_ELIMINACION);
        dlg.setTitle("Confirmación");
        dlg.setHeaderText("Eliminar teléfono " + etiqueta(sel)
                + "\nDejará de aparecer en el inventario. Su historial se conserva.");
        dlg.setContentText("Motivo:");
        estilizar(dlg, false);
        Optional<String> motivo = dlg.showAndWait();
        if (motivo.isEmpty()) return;

        Alert conf = new Alert(AlertType.CONFIRMATION,
                "¿Eliminar el teléfono " + etiqueta(sel) + " por motivo \"" + motivo.get() + "\"?\n\n"
              + "Esta acción no se puede deshacer desde la aplicación.", ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar teléfono");
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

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
            estilizar(a, false);
            a.showAndWait();
        });
    }

    /** Estilo de la app para cualquier Dialog/Alert/ChoiceDialog: fondo, botón principal naranja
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