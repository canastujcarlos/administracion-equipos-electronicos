package main.java.com.aliprinsa.administracion.gusto.controller;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.StringConverter;
import java.util.concurrent.Callable;
import javafx.scene.control.Button;
import javafx.scene.control.Dialog;
import main.java.com.aliprinsa.administracion.gusto.util.ComboEliminableUtil;
import main.java.com.aliprinsa.administracion.gusto.model.Catalogo;
import main.java.com.aliprinsa.administracion.gusto.model.DatosComputo;
import main.java.com.aliprinsa.administracion.gusto.model.Equipo;
import main.java.com.aliprinsa.administracion.gusto.repository.EquipoRepository;
import main.java.com.aliprinsa.administracion.gusto.service.EquipoService;
import main.java.com.aliprinsa.administracion.gusto.util.EstadosFuncionales;
import main.java.com.aliprinsa.administracion.gusto.util.ManejadorErrores;
import main.java.com.aliprinsa.administracion.gusto.util.SesionActual;
import main.java.com.aliprinsa.administracion.gusto.util.TareasBD;
import main.java.com.aliprinsa.administracion.gusto.util.TiposEquipo;

public class EquipoFormController {
   
    private static final String CSS = "/main/resources/css/equipos-view.css";

    @FXML private Label lblTitulo, lblError, lblLevantadoPor;

    // Identificacion y red
    @FXML private TextField txtCodigo, txtModelo, txtSerie, txtHostname, txtMac, txtIp;
    private final List<Catalogo> marcasCatalogo = new ArrayList<>();
    private final List<Catalogo> sedesCatalogo = new ArrayList<>();
    private final List<Catalogo> ubicacionesCatalogo = new ArrayList<>();

    // Ubicacion y estado (sede y ubicacion son combos EDITABLES: se elige o se escribe)
    @FXML private ComboBox<String> cmbSede, cmbUbicacion;
    @FXML private ComboBox<Catalogo> cmbEstadoFisico, cmbEstadoFuncional;
    @FXML private CheckBox chkRequiereAtencion;

    @FXML private ComboBox<Catalogo> cmbTipo;
    @FXML private ComboBox<String> cmbMarca;   // ahora editable, como en Teléfonos.
    
    
    // Fechas
    @FXML private DatePicker dpLevantamiento;

    // Datos de computo (solo PC: ver TiposEquipo)
    @FXML private VBox boxComputo;
    @FXML private TextField txtProcesador, txtVersionSo, txtAntivirus;
    @FXML private ComboBox<Integer> cmbRam, cmbCapacidadDisco;
    @FXML private ComboBox<String> cmbTipoDisco, cmbDominio;
    @FXML private ComboBox<Catalogo> cmbSo;

    @FXML private TextArea txtAccesorios, txtObservaciones;

    private final EquipoService service = new EquipoService(new EquipoRepository());
    private final Map<String, Integer> sedeIds = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private Equipo equipoEditado;          // null = alta
    private Integer sedeSolicitada;        // sede cuyas ubicaciones se estan mostrando (evita respuestas tardias)
    private boolean guardado = false;
    private boolean ocupado = false;   // evita doble clic mientras se guarda

    public boolean seGuardo() { return guardado; }

    @FXML
    private void initialize() {
    cmbTipoDisco.setItems(FXCollections.observableArrayList(EquipoService.TIPOS_DISCO));
    configurarCapacidad(cmbRam, EquipoService.OPCIONES_RAM_GB, false);
    configurarCapacidad(cmbCapacidadDisco, EquipoService.OPCIONES_DISCO_GB, true);

    cmbDominio.setEditable(true);
    cmbDominio.setItems(FXCollections.observableArrayList(EquipoService.DOMINIOS));

    boxComputo.managedProperty().bind(boxComputo.visibleProperty());
    boxComputo.setVisible(false);
    cmbTipo.getSelectionModel().selectedItemProperty().addListener((obs, ant, tipo) ->
            boxComputo.setVisible(tipo != null && TiposEquipo.requiereComputo(tipo.nombre())));

    cmbMarca.setEditable(true);
    cmbMarca.setPromptText("Elige una o escribe una nueva");
    cmbSede.setEditable(true);
    cmbSede.setPromptText("Elige o escribe la sede");
    cmbUbicacion.setEditable(true);
    cmbUbicacion.setPromptText("Elige o escribe la ubicación");

    cmbSede.getEditor().textProperty().addListener((obs, ant, txt) -> sedeCambio(txt));

    // "✕" para eliminar del catálogo (las listas son campos, así que se aplica una sola vez)
    ComboEliminableUtil.aplicar(cmbMarca, marcasCatalogo, this::eliminarMarca);
    ComboEliminableUtil.aplicar(cmbSede, sedesCatalogo, this::eliminarSede);
    ComboEliminableUtil.aplicar(cmbUbicacion, ubicacionesCatalogo, this::eliminarUbicacion);
}

    /** Llamar justo despues de cargar el FXML. null = nuevo equipo. */
    public void setEquipo(Equipo e) {
        this.equipoEditado = e;
        lblTitulo.setText(e == null ? "Nueva computadora" : "Editar computadora " + e.codigoInventario());

        if (e == null) {
            dpLevantamiento.setValue(LocalDate.now());
            lblLevantadoPor.setText(SesionActual.haySesion()
                    ? "Se registrará a nombre de: " + SesionActual.getNombreCompleto() : "");
        } else {
            lblLevantadoPor.setText(e.levantadoPor() == null ? "" : "Levantado por: " + e.levantadoPor());
        }
        cargarCatalogos();
    }

    // ---------- Carga de catalogos ----------

    private void cargarCatalogos() {
    Task<List<List<Catalogo>>> task = new Task<>() {
        @Override protected List<List<Catalogo>> call() throws Exception {
            return List.of(service.tipos(), service.marcas(), service.sedes(),
                           service.estadosFisicos(), service.estadosFuncionales(),
                           service.sistemasOperativos());
        }
    };
    task.setOnSucceeded(ev -> {
        List<List<Catalogo>> c = task.getValue();
        cmbTipo.setItems(FXCollections.observableArrayList(c.get(0)));

        marcasCatalogo.clear();
        marcasCatalogo.addAll(c.get(1));
        ponerItems(cmbMarca, nombres(marcasCatalogo));

        sedeIds.clear();
        sedesCatalogo.clear();
        sedesCatalogo.addAll(c.get(2));
        for (Catalogo s : sedesCatalogo) sedeIds.put(s.nombre(), s.id());
        ponerItems(cmbSede, nombres(sedesCatalogo));

        cmbEstadoFisico.setItems(FXCollections.observableArrayList(c.get(3)));
        boolean enBaja = equipoEditado != null && esBaja(equipoEditado.estadoFuncional());
        List<Catalogo> estados = enBaja ? c.get(4)
                : c.get(4).stream().filter(x -> !esBaja(x.nombre())).toList();
        cmbEstadoFuncional.setItems(FXCollections.observableArrayList(estados));
        cmbEstadoFuncional.setDisable(enBaja);
        cmbSo.setItems(conOpcion("— Sin definir —", c.get(5)));

        if (equipoEditado != null) llenarCampos(equipoEditado);
        else valoresPorDefecto();
    });
    task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
    TareasBD.ejecutar(task);
}

    /** Se llama cada vez que cambia el texto de la sede. Solo consulta si coincide con una sede existente. */
    private void sedeCambio(String texto) {
    Integer id = texto == null ? null : sedeIds.get(texto.trim());
    if (Objects.equals(id, sedeSolicitada)) return;
    sedeSolicitada = id;
    if (id == null) {
        ubicacionesCatalogo.clear();
        ponerItems(cmbUbicacion, List.of());
    } else {
        cargarUbicaciones(id);
    }
}

private void cargarUbicaciones(int sedeId) {
    Task<List<Catalogo>> task = new Task<>() {
        @Override protected List<Catalogo> call() throws Exception {
            return service.ubicacionesPorSede(sedeId);
        }
    };
    task.setOnSucceeded(ev -> {
        if (!Objects.equals(sedeSolicitada, sedeId)) return;
        ubicacionesCatalogo.clear();
        ubicacionesCatalogo.addAll(task.getValue());
        ponerItems(cmbUbicacion, nombres(ubicacionesCatalogo));
    });
    task.setOnFailed(ev -> mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException())));
    TareasBD.ejecutar(task);
}

    private void valoresPorDefecto() {
        // Se elige por NOMBRE porque los catalogos llegan ordenados alfabeticamente
        seleccionarPorNombre(cmbEstadoFuncional, "Operativo");
        seleccionarPorNombre(cmbEstadoFisico, "Bueno");
        cmbSo.getSelectionModel().selectFirst();
    }

    // ---------- Edicion: llenar el formulario ----------

    private void llenarCampos(Equipo e) {
        txtCodigo.setText(e.codigoInventario());
        txtModelo.setText(e.modelo());
        txtSerie.setText(e.numeroSerie());
        txtHostname.setText(e.hostname());
        txtMac.setText(e.macAddress());
        txtIp.setText(e.ipAddress());
        chkRequiereAtencion.setSelected(e.requiereAtencion());
        dpLevantamiento.setValue(e.fechaLevantamiento());
        txtAccesorios.setText(e.accesorios());
        txtObservaciones.setText(e.observaciones());

        seleccionar(cmbTipo, e.tipoId());
        fijarTexto(cmbMarca, e.marca());   // si tu accesor se llama distinto, ajusta el nombre       
        seleccionar(cmbEstadoFisico, e.estadoFisicoId());
        seleccionar(cmbEstadoFuncional, e.estadoFuncionalId());

        // Sede y ubicacion como texto (al fijar la sede se cargan sus ubicaciones sugeridas)
        fijarTexto(cmbUbicacion, e.ubicacion());
        fijarTexto(cmbSede, e.sede());

        DatosComputo c = e.computo();
        if (c != null) {
            txtProcesador.setText(c.procesador());
            fijarCapacidad(cmbRam, c.ramGb());
            cmbTipoDisco.setValue(c.tipoDisco());
            fijarCapacidad(cmbCapacidadDisco, c.capacidadDiscoGb());
            if (c.soId() != null) seleccionar(cmbSo, c.soId()); else cmbSo.getSelectionModel().selectFirst();
            txtVersionSo.setText(c.versionSo());
            fijarTexto(cmbDominio, c.dominioGrupo());
            txtAntivirus.setText(c.antivirus());
        } else {
            cmbSo.getSelectionModel().selectFirst();
        }
    }

    // ---------- Guardar ----------

    @FXML
    private void guardar() {
    if (ocupado) return;
    lblError.setText("");

    final DatosComputo computo;
    try {
        computo = boxComputo.isVisible() ? leerComputo() : null;
    } catch (IllegalArgumentException ex) {
        mostrarError(ex.getMessage());
        return;
    }

    if (equipoEditado != null && equipoEditado.computo() != null && computo == null) {
        Alert conf = new Alert(Alert.AlertType.CONFIRMATION,
                "Esta computadora tiene datos de cómputo (CPU, RAM, disco, sistema operativo...) y al guardar "
              + "se borrarán.\n\n¿Continuar?", ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Se borrarán los datos de cómputo");
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
    }

    final String marca = textoDe(cmbMarca);
    final String usernameActual = SesionActual.getUsername();
    ocupado = true;

    // 1) devuelve la marca existente o la crea (0 = vacía; el service valida que sea obligatoria)
    Task<Integer> marcaTask = new Task<>() {
        @Override protected Integer call() throws Exception {
            return marca == null ? 0 : service.crearMarca(marca).id();
        }
    };
    marcaTask.setOnSucceeded(ev -> {
        Equipo e = construirEquipo(marcaTask.getValue(), computo);

        // 2) guardar el equipo
        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.guardar(e, usernameActual);
                return null;
            }
        };
        task.setOnSucceeded(ev2 -> {
            guardado = true;
            ((Stage) lblError.getScene().getWindow()).close();
        });
        task.setOnFailed(ev2 -> {
            ocupado = false;
            mostrarError(ManejadorErrores.mensajeParaUsuario(task.getException()));
        });
        TareasBD.ejecutar(task);
    });
    marcaTask.setOnFailed(ev -> {
        ocupado = false;
        mostrarError(ManejadorErrores.mensajeParaUsuario(marcaTask.getException()));
    });
    TareasBD.ejecutar(marcaTask);
    }

    private Equipo construirEquipo(int marcaId, DatosComputo computo) {
    return new Equipo(
            equipoEditado == null ? null : equipoEditado.id(),
            txtCodigo.getText(),
            idDe(cmbTipo), null,
            marcaId, null,
            txtModelo.getText(),
            txtSerie.getText(),
            txtHostname.getText(),
            txtMac.getText(),
            txtIp.getText(),
            null, textoDe(cmbUbicacion),
            textoDe(cmbSede),
            idDe(cmbEstadoFisico), null,
            idDe(cmbEstadoFuncional), null,
            chkRequiereAtencion.isSelected(),
            dpLevantamiento.getValue(),
            null,
            null,
            txtAccesorios.getText(),
            txtObservaciones.getText(),
            null, null, null,
            computo);
      }

    private DatosComputo leerComputo() {
        Catalogo so = cmbSo.getValue();
        return new DatosComputo(
                txtProcesador.getText(),
                capacidadDe(cmbRam),
                cmbTipoDisco.getValue(),
                capacidadDe(cmbCapacidadDisco),
                (so == null || so.id() == 0) ? null : so.id(), null,
                txtVersionSo.getText(),
                textoDe(cmbDominio),
                txtAntivirus.getText());
    }

    @FXML
    private void cancelar() {
        ((Stage) lblError.getScene().getWindow()).close();
    }

    // ---------- Utilidades ----------

       /** Combo de capacidades fijas (RAM / disco). El valor 0 significa "Sin definir". */
    private static void configurarCapacidad(ComboBox<Integer> combo, List<Integer> opciones, boolean esDisco) {
        List<Integer> items = new ArrayList<>();
        items.add(0);
        items.addAll(opciones);
        combo.setItems(FXCollections.observableArrayList(items));
        combo.setConverter(new StringConverter<>() {
            @Override public String toString(Integer v) {
                if (v == null || v == 0) return "— Sin definir —";
                if (esDisco && v >= 1000 && v % 1000 == 0) return (v / 1000) + " TB";
                return v + " GB";
            }
            @Override public Integer fromString(String s) { return null; }
        });
        combo.getSelectionModel().selectFirst();
    }

    /** Selecciona el valor; si es un valor antiguo que no está en la lista, lo agrega para no perderlo. */
    private static void fijarCapacidad(ComboBox<Integer> combo, Integer valor) {
        if (valor == null || valor <= 0) {
            combo.getSelectionModel().selectFirst();
            return;
        }
        if (!combo.getItems().contains(valor)) {
            ObservableList<Integer> items = combo.getItems();
            int pos = 1;
            while (pos < items.size() && items.get(pos) < valor) pos++;
            items.add(pos, valor);
        }
        combo.setValue(valor);
    }

    private static Integer capacidadDe(ComboBox<Integer> combo) {
        Integer v = combo.getValue();
        return (v == null || v == 0) ? null : v;
    }

    private static ObservableList<Catalogo> conOpcion(String textoOpcion, List<Catalogo> items) {
        List<Catalogo> l = new ArrayList<>();
        l.add(new Catalogo(0, textoOpcion));
        l.addAll(items);
        return FXCollections.observableArrayList(l);
    }

    /** Id del combo (0 si no hay nada seleccionado): para campos obligatorios. */
    private static int idDe(ComboBox<Catalogo> cmb) {
        return cmb.getValue() == null ? 0 : cmb.getValue().id();
    }

    /** Texto de un combo editable (lo escrito, aunque no se haya confirmado con Enter); null si esta vacio. */
    private static String textoDe(ComboBox<String> cmb) {
        String t = cmb.getEditor().getText();
        return (t == null || t.isBlank()) ? null : t.trim();
    }

    private static void fijarTexto(ComboBox<String> cmb, String s) {
        cmb.setValue(s);
        cmb.getEditor().setText(s == null ? "" : s);
    }

    /** Cambia las sugerencias de un combo editable sin perder lo que el usuario ya escribio. */
    private static void ponerItems(ComboBox<String> cmb, List<String> items) {
        String texto = cmb.getEditor().getText();
        cmb.setItems(FXCollections.observableArrayList(items));
        cmb.getEditor().setText(texto == null ? "" : texto);
    }

    private static void seleccionar(ComboBox<Catalogo> cmb, int id) {
        for (Catalogo c : cmb.getItems()) {
            if (c.id() == id) { cmb.getSelectionModel().select(c); return; }
        }
    }

    private static boolean esBaja(String estadoFuncional) {
        return EstadosFuncionales.categoria(estadoFuncional) == EstadosFuncionales.Categoria.BAJA;
    }

    private static void seleccionarPorNombre(ComboBox<Catalogo> cmb, String nombre) {
        for (Catalogo c : cmb.getItems()) {
            if (c.nombre().equals(nombre)) { cmb.getSelectionModel().select(c); return; }
        }
        cmb.getSelectionModel().selectFirst();
    }

    private void mostrarError(String msg) {
        Platform.runLater(() -> lblError.setText(msg));
    }
    
    //metodos nuevos
    private static List<String> nombres(List<Catalogo> lista) {
    return lista.stream().map(Catalogo::nombre).toList();
    }

    private static void limpiarSiIgual(ComboBox<String> cmb, String nombre) {
    if (nombre.equalsIgnoreCase(cmb.getEditor().getText())) cmb.getEditor().clear();
    }

    private void eliminarMarca(Catalogo m, Runnable alExito) {
    confirmarYEliminar("marca", m, true,
            () -> service.contarEquiposPorMarca(m.id()),
            () -> { service.eliminarMarca(m.id()); return null; },
            () -> { limpiarSiIgual(cmbMarca, m.nombre()); alExito.run(); });
    }

    private void eliminarSede(Catalogo s, Runnable alExito) {
    confirmarYEliminar("sede", s, true,
            () -> service.contarEquiposPorSede(s.id()),
            () -> { service.eliminarSede(s.id()); return null; },
            () -> { sedeIds.remove(s.nombre()); limpiarSiIgual(cmbSede, s.nombre()); alExito.run(); });
    }

    private void eliminarUbicacion(Catalogo u, Runnable alExito) {
    confirmarYEliminar("ubicación", u, false,
            () -> service.contarEquiposPorUbicacion(u.id()),
            () -> { service.eliminarUbicacion(u.id()); return null; },
            () -> { limpiarSiIgual(cmbUbicacion, u.nombre()); alExito.run(); });
    }

    /** bloquearSiEnUso = true: si hay equipos usándolo, solo avisa y no elimina. */
    private void confirmarYEliminar(String tipo, Catalogo item, boolean bloquearSiEnUso,
                                Callable<Integer> contar, Callable<Void> eliminar, Runnable alExito) {
    Task<Integer> conteo = new Task<>() {
        @Override protected Integer call() throws Exception { return contar.call(); }
    };
    conteo.setOnSucceeded(ev -> {
        int cantidad = conteo.getValue();

        if (cantidad > 0 && bloquearSiEnUso) {
            Alert info = new Alert(Alert.AlertType.INFORMATION,
                    "Hay " + cantidad + " equipo(s) usando la " + tipo + " «" + item.nombre() + "».\n"
                  + "Cámbiales la " + tipo + " antes de eliminarla.", ButtonType.OK);
            info.setHeaderText("No se puede eliminar");
            estilizar(info, false);
            info.showAndWait();
            return;
        }

        String detalle = cantidad == 0
                ? "¿Eliminar la " + tipo + " «" + item.nombre() + "»?"
                : "Hay " + cantidad + " equipo(s) con la " + tipo + " «" + item.nombre() + "».\n"
                  + "Si la eliminas, se quedarán sin " + tipo + " (el dato del equipo no se pierde, solo la etiqueta).\n\n"
                  + "¿Eliminar la " + tipo + " «" + item.nombre() + "»?";
        Alert conf = new Alert(Alert.AlertType.CONFIRMATION, detalle, ButtonType.YES, ButtonType.NO);
        conf.setHeaderText("Eliminar " + tipo);
        estilizar(conf, true);
        if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;

        Task<Void> borrar = new Task<>() {
            @Override protected Void call() throws Exception { return eliminar.call(); }
        };
        borrar.setOnSucceeded(ev2 -> alExito.run());
        borrar.setOnFailed(ev2 -> mostrarError(ManejadorErrores.mensajeParaUsuario(borrar.getException())));
        TareasBD.ejecutar(borrar);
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