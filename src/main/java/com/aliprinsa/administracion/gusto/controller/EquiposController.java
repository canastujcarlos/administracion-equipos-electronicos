package main.java.com.aliprinsa.administracion.gusto.controller;

import java.io.File;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javafx.application.Platform;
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
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.FileChooser;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.beans.binding.Bindings;
import java.util.Optional;
import javafx.scene.control.ChoiceDialog;
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;
import main.java.com.aliprinsa.administracion.gusto.util.Permisos;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.Equipo;
import main.java.com.aliprinsa.administracion.gusto.repository.EquipoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.EquipoService;
import main.java.com.aliprinsa.administracion.gusto.service.ExcelExportService;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;

public class EquiposController {

    private static final String FORM_FXML = "/main/resources/view/equipo-form-view.fxml";
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private TextField txtBuscar;
    @FXML private ComboBox<Catalogo> cmbTipo;
    @FXML private ComboBox<Catalogo> cmbEstado;
    @FXML private Label lblResultados;
    @FXML private Button btnNuevo;
    @FXML private Button btnEditar;
    @FXML private Button btnBaja;
    @FXML private Button btnEliminar;

    @FXML private TableView<Equipo> tabla;
    @FXML private TableColumn<Equipo, String> colCodigo, colTipo, colMarca, colModelo, colSerie,
                                              colUbicacion, colEstado, colResponsable;

    private final EquipoService service = new EquipoService(new EquipoRepository());

    /** Numero de la ultima busqueda pedida: solo esa puede pintar la tabla (las anteriores se descartan). */
    private final AtomicInteger ultimaCarga = new AtomicInteger();

    @FXML
    private void initialize() {
    // Consultor: solo lectura. Se ocultan las acciones que modifican datos.
    if (!Permisos.puedeModificar()) {
        btnNuevo.setVisible(false); btnNuevo.setManaged(false);
        btnEditar.setVisible(false); btnEditar.setManaged(false);
        btnBaja.setVisible(false); btnBaja.setManaged(false);
    }
    //Eliminar solo lo ve el administrador
    if (!SesionActual.esAdministrador()) {
        btnEliminar.setVisible(false); btnEliminar.setManaged(false);
    }

    colCodigo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().codigoInventario()));
    colTipo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().tipo()));
    colMarca.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().marca()));
    colModelo.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().modelo()));
    colSerie.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().numeroSerie()));
    colUbicacion.setCellValueFactory(c -> new ReadOnlyStringWrapper(sedeYUbicacion(c.getValue())));
    colUbicacion.setCellFactory(col -> new TableCell<>() {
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
    colEstado.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().estadoFuncional()));
    colResponsable.setCellValueFactory(c -> new ReadOnlyStringWrapper(nvl(c.getValue().responsable(), "Sin asignar")));

    // Estado como insignia pastel
    colEstado.setCellFactory(col -> new TableCell<>() {
        private final Label badge = new Label();

        @Override
        protected void updateItem(String estado, boolean empty) {
            super.updateItem(estado, empty);
            if (empty || estado == null) {
                setGraphic(null);
                setText(null);
                return;
            }
            badge.setText(estado);
            badge.getStyleClass().setAll("badge", claseEstado(estado));
            setGraphic(badge);
            setText(null);
        }
    });

    // Editar / Dar de baja solo se habilitan con una fila seleccionada
    btnEditar.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());
    btnBaja.disableProperty().bind(tabla.getSelectionModel().selectedItemProperty().isNull());

    // Eliminar solo se habilita con una fila seleccionada que YA esta dada de baja
    btnEliminar.disableProperty().bind(Bindings.createBooleanBinding(() -> {
        Equipo s = tabla.getSelectionModel().getSelectedItem();
        return s == null || !esBaja(s);
    }, tabla.getSelectionModel().selectedItemProperty()));

    // El boton cambia de texto y de color segun el estado de la fila
    tabla.getSelectionModel().selectedItemProperty().addListener((obs, anterior, sel) -> {
        boolean baja = sel != null && esBaja(sel);
        btnBaja.setText(baja ? "Recuperar" : "Dar de baja");
        btnBaja.getStyleClass().remove("btn-recuperar");     // evita duplicados
        if (baja) btnBaja.getStyleClass().add("btn-recuperar");
    });

    // Doble clic = editar
    tabla.setOnMouseClicked(ev -> { if (ev.getClickCount() == 2 && Permisos.puedeModificar()) editar(); });

    // Buscar al presionar Enter. Los combos se activan despues de cargar los filtros.
    txtBuscar.setOnAction(e -> cargar());

    cargarFiltros();
    }

    /** Activa/desactiva la busqueda automatica al cambiar un combo (evita busquedas dobles al llenarlos por codigo). */
    private void filtrosAutomaticos(boolean activo) {
        EventHandler<ActionEvent> h = activo ? e -> cargar() : null;
        cmbTipo.setOnAction(h);
        cmbEstado.setOnAction(h);
    }

    // ---------- Carga de datos (en el hilo de BD para no congelar la ventana) ----------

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
            cargar();                                   // una sola carga inicial
        });
        task.setOnFailed(ev -> error("No se pudieron cargar los filtros", task.getException()));
        TareasBD.ejecutar(task);
    }
    
    private void recuperar(Equipo sel) {
    // Primero se cargan los estados (hilo de BD) y luego se le pregunta al usuario
    Task<List<Catalogo>> carga = new Task<>() {
        @Override protected List<Catalogo> call() throws Exception {
            return service.estadosFuncionales();
        }
    };
    carga.setOnSucceeded(ev -> {
        List<Catalogo> opciones = carga.getValue().stream()
                .filter(c -> EstadosFuncionales.categoria(c.nombre()) != EstadosFuncionales.Categoria.BAJA)
                .toList();
        if (opciones.isEmpty()) return;

        Catalogo porDefecto = opciones.stream()
                .filter(c -> EstadosFuncionales.categoria(c.nombre()) == EstadosFuncionales.Categoria.OK)
                .findFirst().orElse(opciones.get(0));

        ChoiceDialog<Catalogo> dlg = new ChoiceDialog<>(porDefecto, opciones);
        dlg.setTitle("Confirmación");
        dlg.setHeaderText("Recuperar computadora " + sel.codigoInventario()
        + "\nSi tenía responsable, su asignación se restablecerá.");
        dlg.setContentText("Estado al que vuelve:");
        estilizar(dlg);

        Optional<Catalogo> elegido = dlg.showAndWait();
        if (elegido.isEmpty()) return;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.recuperar(sel.id(), elegido.get().id());
                return null;
            }
        };
        task.setOnSucceeded(e2 -> cargar());
        // recuperar() (dentro de carga.setOnSucceeded)
        task.setOnFailed(e2 -> { cargar(); error("No se pudo recuperar la computadora", task.getException()); });
        TareasBD.ejecutar(task);
    });
    carga.setOnFailed(ev -> error("No se pudieron cargar los estados", carga.getException()));
    TareasBD.ejecutar(carga);
    }

    @FXML
    private void cargar() {
        final int ticket = ultimaCarga.incrementAndGet();
        String texto = txtBuscar.getText();
        Integer tipo = idDe(cmbTipo);
        Integer estado = idDe(cmbEstado);

        Task<List<Equipo>> task = new Task<>() {
            @Override protected List<Equipo> call() throws Exception {
                return service.listar(texto, tipo, estado);
            }
        };
        task.setOnSucceeded(ev -> {
            if (ticket != ultimaCarga.get()) return;    // ya se pidio una busqueda mas nueva
            tabla.setItems(FXCollections.observableArrayList(task.getValue()));
            lblResultados.setText(task.getValue().size() + " computadora(s)");
        });
        task.setOnFailed(ev -> {
            if (ticket != ultimaCarga.get()) return;
            error("No se pudo cargar el inventario", task.getException());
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

    // ---------- Acciones ----------

    @FXML
    private void nuevo() {
        abrirFormulario(null);
    }

    @FXML
    private void editar() {
        Equipo sel = tabla.getSelectionModel().getSelectedItem();
        if (sel != null) abrirFormulario(sel);
    }

    @FXML
    private void darDeBaja() {
    Equipo sel = tabla.getSelectionModel().getSelectedItem();
    if (sel == null) return;

    // Si el equipo ya esta de baja, este mismo boton dice "Recuperar": se recupera y se termina aqui
    if (esBaja(sel)) {
        recuperar(sel);
        return;
    }
    Alert conf = new Alert(AlertType.CONFIRMATION,
            "La computadora " + sel.codigoInventario() + " pasará a \"Fuera de servicio\" y, si tiene un responsable, se cerrará su asignación. "
          + "El historial se conserva.\n\n¿Continuar?",
            ButtonType.YES, ButtonType.NO);
    conf.setHeaderText("Dar de baja computadora");
    estilizar(conf);
    if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

    Task<Void> task = new Task<>() {
        @Override protected Void call() throws Exception {
            service.darDeBaja(sel.id());
            return null;
        }
    };
    task.setOnSucceeded(ev -> cargar());
    // darDeBaja()
    task.setOnFailed(ev -> { cargar(); error("No se pudo dar de baja la computadora", task.getException()); });
    TareasBD.ejecutar(task);
   }
    
    @FXML
    private void eliminar() {
    Equipo sel = tabla.getSelectionModel().getSelectedItem();
    if (sel == null || !esBaja(sel)) return;

    // Paso 1: elegir el motivo
    ChoiceDialog<String> dlg = new ChoiceDialog<>("Vendido", EquipoService.MOTIVOS_ELIMINACION);
    dlg.setTitle("Confirmación");
    dlg.setHeaderText("Eliminar computadora " + sel.codigoInventario()
            + "\nDejará de aparecer en el inventario. Su historial se conserva.");
    dlg.setContentText("Motivo:");
    estilizar(dlg);
    Optional<String> motivo = dlg.showAndWait();
    if (motivo.isEmpty()) return;

    // Paso 2: confirmacion final (accion delicada)
    Alert conf = new Alert(AlertType.CONFIRMATION,
            "¿Eliminar la computadora " + sel.codigoInventario() + " por motivo \"" + motivo.get() + "\"?\n\n"
          + "Esta acción no se puede deshacer desde la aplicación.",
            ButtonType.YES, ButtonType.NO);
    conf.setHeaderText("Eliminar computadora");
    estilizar(conf);
    if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

    Task<Void> task = new Task<>() {
        @Override protected Void call() throws Exception {
            service.eliminar(sel.id(), motivo.get());
            return null;
        }
    };
    task.setOnSucceeded(ev -> cargar());
    task.setOnFailed(ev -> { cargar(); error("No se pudo eliminar la computadora", task.getException()); });
    TareasBD.ejecutar(task);
    }

    
    private void abrirFormulario(Equipo equipo) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource(FORM_FXML));
            Parent root = loader.load();
            EquipoFormController form = loader.getController();
            form.setEquipo(equipo);

            Stage dialogo = new Stage();
            dialogo.initModality(Modality.APPLICATION_MODAL);
            dialogo.initOwner(tabla.getScene().getWindow());
            dialogo.setTitle(equipo == null ? "Nueva computadora" : "Editar computadora");
            dialogo.setScene(new Scene(root));
            dialogo.showAndWait();

            if (form.seGuardo()) cargar();
        } catch (Exception ex) {
           error("No se pudo abrir el formulario", ex);
        }
    }

    @FXML
    private void exportarExcel() {
        // Exporta lo que se ve en la tabla (respeta búsqueda y filtros)
        List<Equipo> datos = new ArrayList<>(tabla.getItems());
        if (datos.isEmpty()) {
            Alert a = new Alert(AlertType.INFORMATION, "No hay computadoras para exportar.");
            a.setHeaderText("Sin datos");
            estilizar(a);
            a.showAndWait();
            return;
        }

        FileChooser fc = new FileChooser();
        fc.setTitle("Guardar reporte de inventario");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Excel (*.xlsx)", "*.xlsx"));
        fc.setInitialFileName("inventario-computadoras-"
                + LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) + ".xlsx");

        File destino = fc.showSaveDialog(tabla.getScene().getWindow());
        if (destino == null) return;   // canceló

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                new ExcelExportService().exportarEquipos(datos, destino);
                return null;
            }
        };
        task.setOnSucceeded(ev -> {
            Alert a = new Alert(AlertType.INFORMATION, "Reporte guardado en:\n" + destino.getAbsolutePath());
            a.setHeaderText("Exportación exitosa");
            estilizar(a);
            a.showAndWait();
        });
        task.setOnFailed(ev -> error("No se pudo generar el Excel", task.getException()));
        TareasBD.ejecutar(task);
    }

    // ---------- Utilidades ----------

    
    private static boolean esBaja(Equipo e) {
    return EstadosFuncionales.categoria(e.estadoFuncional()) == EstadosFuncionales.Categoria.BAJA;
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

    private static String nvl(String s, String def) {
        return s == null ? def : s;
    }

    /** Sede y ubicación juntas, como "Oficina Central — KM 10.5"; si falta alguna, solo se muestra la otra. */
    private static String sedeYUbicacion(Equipo e) {
        String sede = e.sede();
        String ubicacion = e.ubicacion();
        if (sede == null && ubicacion == null) return "—";
        if (sede == null) return ubicacion;
        if (ubicacion == null) return sede;
        return sede + " — " + ubicacion;
    }

    /** Estilo de la app para cualquier Dialog/Alert/ChoiceDialog: fondo, botón principal naranja y secundario azul. */
    private void estilizar(Dialog<?> d) {
     var pane = d.getDialogPane();
      if (d.getOwner() == null) d.initOwner(tabla.getScene().getWindow());   // <-- NUEVO
       pane.getStylesheets().add(getClass().getResource(CSS).toExternalForm());

        pane.getStyleClass().add("form-dialog");
        d.setGraphic(null);                                   // quita el icono azul de "?"
        for (ButtonType t : pane.getButtonTypes()) {
            Button b = (Button) pane.lookupButton(t);
            if (b == null) continue;
            boolean secundario = t == ButtonType.NO || t.getButtonData().isCancelButton();
            b.getStyleClass().add(secundario ? "btn-secundario" : "btn-primario");
        }
    }

    private void error(String mensaje, Throwable t) {
    String detalle = (t == null) ? mensaje : ManejadorErrores.mensajeParaUsuario(t);
    Platform.runLater(() -> {
        Alert a = new Alert(AlertType.ERROR, detalle);
        a.setHeaderText(mensaje);
        estilizar(a);
        a.showAndWait();
    });
   }
}