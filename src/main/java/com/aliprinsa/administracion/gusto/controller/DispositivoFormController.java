package main.java.com.aliprinsa.administracion.gusto.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Dispositivo;
import main.java.com.aliprinsa.administracion.gusto.repository.DispositivoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.DispositivoService;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.ComboEliminableUtil;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.ReglaNegocioException;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;

public class DispositivoFormController {

    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private Label lblTitulo, lblError;
    @FXML private TextField txtCodigo, txtModelo, txtSerie, txtIp;
    // Tipo, marca, sede y ubicación son combos EDITABLES: se elige de la lista o se escribe uno nuevo
    @FXML private ComboBox<String> cmbTipo, cmbMarca, cmbSede, cmbUbicacion;
    @FXML private ComboBox<Catalogo> cmbEstadoFisico, cmbEstadoFuncional;
    @FXML private CheckBox chkRequiereAtencion;
    @FXML private TextArea txtObservaciones;

    private final DispositivoService service = new DispositivoService(new DispositivoRepository());
    private final Map<String, Integer> sedeIds = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private final List<Catalogo> sedesCatalogo = new ArrayList<>();
    private Dispositivo editado;          // null = alta
    private Integer sedeSolicitada;       // sede cuyas ubicaciones se están mostrando (evita respuestas tardías)
    private boolean guardado = false;
    private boolean ocupado = false;

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
        cmbSede.getEditor().textProperty().addListener((obs, ant, txt) -> sedeCambio(txt));
    }

    /** Llamar justo después de cargar el FXML. null = nuevo dispositivo. */
    public void setDispositivo(Dispositivo d) {
        this.editado = d;
        lblTitulo.setText(d == null ? "Nuevo dispositivo" : "Editar dispositivo " + d.codigoInventario());
        cargarCatalogos();
    }

    // ---------- catálogos ----------

    private void cargarCatalogos() {
        Task<List<List<Catalogo>>> task = new Task<>() {
            @Override protected List<List<Catalogo>> call() throws Exception {
                return List.of(service.tipos(), service.marcas(), service.sedes(),
                               service.estadosFisicos(), service.estadosFuncionales());
            }
        };
        task.setOnSucceeded(ev -> {
            List<List<Catalogo>> c = task.getValue();
            ponerItems(cmbTipo, nombres(c.get(0)));
            ponerItems(cmbMarca, nombres(c.get(1)));

            sedeIds.clear();
            sedesCatalogo.clear();
            sedesCatalogo.addAll(c.get(2));
            for (Catalogo s : c.get(2)) sedeIds.put(s.nombre(), s.id());
            ponerItems(cmbSede, nombres(c.get(2)));
            ComboEliminableUtil.aplicar(cmbSede, sedesCatalogo, this::confirmarYEliminarSede);

            cmbEstadoFisico.setItems(FXCollections.observableArrayList(c.get(3)));
            // La BAJA y la RECUPERACIÓN se hacen con sus botones en la lista. Aquí no se ofrece
            // "Fuera de servicio"; si ya está de baja se muestra bloqueado.
            boolean enBaja = editado != null && esBaja(editado.estadoFuncional());
            List<Catalogo> estados = enBaja ? c.get(4) : c.get(4).stream().filter(x -> !esBaja(x.nombre())).toList();
            cmbEstadoFuncional.setItems(FXCollections.observableArrayList(estados));
            cmbEstadoFuncional.setDisable(enBaja);

            if (editado != null) llenarCampos(editado);
            else valoresPorDefecto();
        });
        task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
        TareasBD.ejecutar(task);
    }

    private void sedeCambio(String texto) {
        Integer id = texto == null ? null : sedeIds.get(texto.trim());
        if (Objects.equals(id, sedeSolicitada)) return;
        sedeSolicitada = id;
        if (id == null) ponerItems(cmbUbicacion, List.of());
        else cargarUbicaciones(id);
    }

    private void cargarUbicaciones(int sedeId) {
        Task<List<Catalogo>> task = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception { return service.ubicacionesPorSede(sedeId); }
        };
        task.setOnSucceeded(ev -> {
            if (!Objects.equals(sedeSolicitada, sedeId)) return;   // el usuario ya cambió de sede
            ponerItems(cmbUbicacion, nombres(task.getValue()));
        });
        task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
        TareasBD.ejecutar(task);
    }

    private void valoresPorDefecto() {
        seleccionarPorNombre(cmbEstadoFuncional, "Operativo");
        seleccionarPorNombre(cmbEstadoFisico, "Bueno");
    }

        private void llenarCampos(Dispositivo d) {
        txtCodigo.setText(d.codigoInventario());
        txtModelo.setText(d.modelo());
        txtSerie.setText(d.numeroSerie());
        txtIp.setText(d.ipAddress());
        chkRequiereAtencion.setSelected(d.requiereAtencion());
        txtObservaciones.setText(d.observaciones());

        fijarTexto(cmbTipo, d.tipo());
        fijarTexto(cmbMarca, d.marca());
        seleccionar(cmbEstadoFisico, d.estadoFisicoId());
        seleccionar(cmbEstadoFuncional, d.estadoFuncionalId());
        fijarTexto(cmbUbicacion, d.ubicacion());   // primero la ubicación; al fijar la sede se cargan sus sugerencias
        fijarTexto(cmbSede, d.sede());
    }

    // ---------- guardar ----------

        @FXML
    private void guardar() {
        if (ocupado) return;
        lblError.setText("");

        final String tipoTxt = textoDe(cmbTipo);
        final String marcaTxt = textoDe(cmbMarca);

        // Un tipo o marca escritos que no existen se crean solo si el usuario lo confirma (evita errores de dedo)
        if (tipoTxt != null && !existe(cmbTipo, tipoTxt) && !confirmarNuevo("tipo de dispositivo", tipoTxt)) return;
        if (marcaTxt != null && !existe(cmbMarca, marcaTxt) && !confirmarNuevo("marca", marcaTxt)) return;

        final Integer id = editado == null ? null : editado.id();
        final String codigo = txtCodigo.getText(), modelo = txtModelo.getText(), serie = txtSerie.getText();
        final String ip = txtIp.getText(), obs = txtObservaciones.getText();
        final String ubicacion = textoDe(cmbUbicacion), sede = textoDe(cmbSede);
        final int fisicoId = idDe(cmbEstadoFisico), funcionalId = idDe(cmbEstadoFuncional);
        final boolean atencion = chkRequiereAtencion.isSelected();
        ocupado = true;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                if (tipoTxt == null) throw new ReglaNegocioException("Selecciona el tipo de dispositivo.");
                if (marcaTxt == null) throw new ReglaNegocioException("Selecciona la marca.");
                Catalogo tipo = service.crearTipo(tipoTxt);      // devuelve el existente o lo crea
                Catalogo marca = service.crearMarca(marcaTxt);
                service.guardar(new Dispositivo(id, codigo, tipo.id(), null, marca.id(), null,
                        modelo, serie, ip, null, ubicacion, sede,
                        fisicoId, null, funcionalId, null, atencion, obs,
                        null, null, null));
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

    // ---------- utilidades ----------

    private boolean confirmarNuevo(String etiqueta, String texto) {
        Alert a = new Alert(Alert.AlertType.CONFIRMATION,
                "«" + texto + "» no existe como " + etiqueta + ". ¿Crearlo?", ButtonType.YES, ButtonType.NO);
        a.setHeaderText("Nuevo " + etiqueta);
        return a.showAndWait().orElse(ButtonType.NO) == ButtonType.YES;
    }

    private void confirmarYEliminarSede(Catalogo sede, Runnable alExito) {
        Alert conf = new Alert(Alert.AlertType.CONFIRMATION,
                "¿Eliminar la sede «" + sede.nombre() + "»?", ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar sede");
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> eliminar = new Task<>() {
            @Override protected Void call() throws Exception { service.eliminarSede(sede.id()); return null; }
        };
        eliminar.setOnSucceeded(ev -> {
            sedeIds.remove(sede.nombre());   // evita que quede apuntando a un id ya borrado
            alExito.run();
        });
        eliminar.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(eliminar.getException())));
        TareasBD.ejecutar(eliminar);
    }

    private static boolean existe(ComboBox<String> cmb, String texto) {
        return cmb.getItems().stream().anyMatch(x -> x.equalsIgnoreCase(texto));
    }

    private static List<String> nombres(List<Catalogo> items) {
        List<String> l = new ArrayList<>();
        for (Catalogo c : items) l.add(c.nombre());
        return l;
    }

    /** Cambia las sugerencias de un combo editable sin perder lo que el usuario ya escribió. */
    private static void ponerItems(ComboBox<String> cmb, List<String> items) {
        String actual = cmb.getEditor().getText();
        cmb.setItems(FXCollections.observableArrayList(items));
        cmb.getEditor().setText(actual == null ? "" : actual);
    }

    private static void fijarTexto(ComboBox<String> cmb, String texto) {
        cmb.getEditor().setText(texto == null ? "" : texto);
    }

    private static String textoDe(ComboBox<String> cmb) {
        String t = cmb.getEditor().getText();
        return (t == null || t.isBlank()) ? null : t.trim();
    }

    private static int idDe(ComboBox<Catalogo> cmb) {
        return cmb.getValue() == null ? 0 : cmb.getValue().id();
    }

    private static void seleccionar(ComboBox<Catalogo> cmb, int id) {
        for (Catalogo c : cmb.getItems()) if (c.id() == id) { cmb.setValue(c); return; }
    }

    private static void seleccionarPorNombre(ComboBox<Catalogo> cmb, String nombre) {
        for (Catalogo c : cmb.getItems()) if (c.nombre().equalsIgnoreCase(nombre)) { cmb.setValue(c); return; }
    }

    private static boolean esBaja(String estado) {
        return EstadosFuncionales.categoria(estado) == EstadosFuncionales.Categoria.BAJA;
    }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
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