package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.ArrayList;
import java.util.List;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Telefono;
import main.java.com.aliprinsa.administracion.gusto.repository.TelefonoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.TelefonoService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import javafx.scene.control.Alert;
import javafx.scene.control.Alert.AlertType;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import main.java.com.aliprinsa.administracion.gusto.util.ComboEliminableUtil;

public class TelefonoFormController {

    private static final String SIN_CAPACIDAD = "Sin especificar";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private Label lblTitulo, lblError;
    @FXML private TextField txtNumero, txtSim, txtImei, txtResponsable;
    @FXML private ComboBox<String> cmbMarca, cmbProyecto, cmbCapacidad;

    private final TelefonoService service = new TelefonoService(new TelefonoRepository());
    private boolean guardado = false;
    private boolean ocupado = false;
    private Telefono editado = null;   // null = alta
    private final List<Catalogo> proyectosCatalogo = new ArrayList<>();

    /** Modo edición. Se llama justo después de cargar el FXML (antes de que lleguen los catálogos). */
    public void setTelefono(Telefono t) {
        this.editado = t;
        lblTitulo.setText("Editar teléfono");
        txtNumero.setText(t.numero());
        txtSim.setText(t.sim());
        txtImei.setText(t.imei());
        txtResponsable.setText(t.responsable());
        cmbMarca.setValue(t.marca());
        cmbProyecto.setValue(t.proyecto());
        if (t.capacidadGb() == null) {
            cmbCapacidad.setValue(SIN_CAPACIDAD);
        } else {
            String cap = String.valueOf(t.capacidadGb());
            if (!cmbCapacidad.getItems().contains(cap)) cmbCapacidad.getItems().add(cap);
            cmbCapacidad.setValue(cap);
        }
    }

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
        List<String> caps = new ArrayList<>();
        caps.add(SIN_CAPACIDAD);
        TelefonoService.CAPACIDADES_GB.forEach(c -> caps.add(String.valueOf(c)));
        cmbCapacidad.setItems(FXCollections.observableArrayList(caps));
        cmbCapacidad.setValue(SIN_CAPACIDAD);

        Task<List<Catalogo>> marcas = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.marcas(); }
        };
        marcas.setOnSucceeded(ev -> cmbMarca.setItems(FXCollections.observableArrayList(
                marcas.getValue().stream().map(Catalogo::nombre).toList())));
        marcas.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(marcas.getException())));
        TareasBD.ejecutar(marcas);

        Task<List<Catalogo>> proyectos = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.proyectos(); }
        };
        proyectos.setOnSucceeded(ev -> {
            proyectosCatalogo.clear();
            proyectosCatalogo.addAll(proyectos.getValue());
            cmbProyecto.setItems(FXCollections.observableArrayList(
                    proyectos.getValue().stream().map(Catalogo::nombre).toList()));
            ComboEliminableUtil.aplicar(cmbProyecto, proyectosCatalogo, this::confirmarYEliminarProyecto);
        });
        proyectos.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(proyectos.getException())));
        TareasBD.ejecutar(proyectos);
    }

    @FXML
    private void guardar() {
        if (ocupado) return;
        lblError.setText("");

        final String imei = txtImei.getText();
        final String numero = txtNumero.getText();
        final String sim = txtSim.getText();
        final String responsable = txtResponsable.getText();
        final String marca = cmbMarca.getEditor().getText();          // lo escrito o lo elegido
        final String proyecto = cmbProyecto.getEditor().getText();
        final String capSel = cmbCapacidad.getValue();
        final Integer capacidad = (capSel == null || SIN_CAPACIDAD.equals(capSel)) ? null : Integer.valueOf(capSel);

        ocupado = true;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                Integer marcaId = vacio(marca) ? null : service.crearMarca(marca).id();       // devuelve la existente o la crea
                Integer proyectoId = vacio(proyecto) ? null : service.crearProyecto(proyecto).id();
                if (editado == null) service.crear(imei, marcaId, numero, capacidad, sim, proyectoId, responsable);
                else service.editar(editado, imei, marcaId, numero, capacidad, sim, proyectoId, responsable);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            guardado = true;
            ((Stage) lblError.getScene().getWindow()).close();
        });
        task.setOnFailed(ev -> {
            ocupado = false;
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
        });
        TareasBD.ejecutar(task);
    }

    @FXML
    private void cancelar() {
        ((Stage) lblError.getScene().getWindow()).close();
    }

        private static boolean vacio(String s) { return s == null || s.isBlank(); }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
    }

    private void confirmarYEliminarProyecto(Catalogo proyecto, Runnable alExito) {
        Task<Integer> conteo = new Task<>() {
            @Override protected Integer call() throws Exception { return service.contarTelefonosPorProyecto(proyecto.id()); }
        };
        conteo.setOnSucceeded(ev -> {
            int cantidad = conteo.getValue();
            String detalle = cantidad == 0
                    ? "¿Eliminar \"" + proyecto.nombre() + "\"?"
                    : "Hay " + cantidad + " teléfono(s) con el proyecto \"" + proyecto.nombre() + "\".\n"
                      + "Si lo eliminas, esos teléfonos se quedarán sin proyecto asignado (el dato no se pierde, solo la etiqueta).\n\n"
                      + "¿Eliminar \"" + proyecto.nombre() + "\"?";
            Alert conf = new Alert(AlertType.CONFIRMATION, detalle, ButtonType.YES, ButtonType.NO);
            conf.setHeaderText("Eliminar proyecto");
            estilizar(conf, true);
            if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

            Task<Void> eliminar = new Task<>() {
                @Override protected Void call() throws Exception { service.eliminarProyecto(proyecto.id()); return null; }
            };
            eliminar.setOnSucceeded(ev2 -> alExito.run());
            eliminar.setOnFailed(ev2 -> mostrarError(ManejadorErrores.mensajeParaUsuario(eliminar.getException())));
            TareasBD.ejecutar(eliminar);
        });
        conteo.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(conteo.getException())));
        TareasBD.ejecutar(conteo);
    }

    /** Mismo estilo que el resto de la app para Dialog/Alert. */
    private void estilizar(Dialog<?> d, boolean peligro) {
        var pane = d.getDialogPane();
        if (d.getOwner() == null) d.initOwner(lblError.getScene().getWindow());
        pane.getStylesheets().add(getClass().getResource(CSS).toExternalForm());
        pane.getStyleClass().add("form-dialog");
        d.setGraphic(null);
        for (ButtonType t : pane.getButtonTypes()) {
            Button b = (Button) pane.lookupButton(t);
            if (b == null) continue;
            boolean secundario = t == ButtonType.NO || t.getButtonData().isCancelButton();
            b.getStyleClass().add(secundario ? "btn-secundario" : (peligro ? "btn-peligro" : "btn-primario"));
        }
    }
  }
