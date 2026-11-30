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

    @FXML private Label lblTitulo, lblError, lblLevantadoPor;

    // Identificacion y red
    @FXML private TextField txtCodigo, txtModelo, txtSerie, txtHostname, txtMac, txtIp;
    @FXML private ComboBox<Catalogo> cmbTipo, cmbMarca;

    // Ubicacion y estado (sede y ubicacion son combos EDITABLES: se elige o se escribe)
    @FXML private ComboBox<String> cmbSede, cmbUbicacion;
    @FXML private ComboBox<Catalogo> cmbEstadoFisico, cmbEstadoFuncional;
    @FXML private CheckBox chkRequiereAtencion;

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

        // El bloque de computo solo aparece (y ocupa espacio) para equipos tipo PC
        boxComputo.managedProperty().bind(boxComputo.visibleProperty());
        boxComputo.setVisible(false);
        cmbTipo.getSelectionModel().selectedItemProperty().addListener((obs, ant, tipo) ->
                boxComputo.setVisible(tipo != null && TiposEquipo.requiereComputo(tipo.nombre())));

        // Sede y ubicacion: se puede elegir de la lista o escribir una nueva
        cmbSede.setEditable(true);
        cmbSede.setPromptText("Elige o escribe la sede");
        cmbUbicacion.setEditable(true);
        cmbUbicacion.setPromptText("Elige o escribe la ubicación");

        // Al escribir/elegir una sede existente se sugieren sus ubicaciones
        cmbSede.getEditor().textProperty().addListener((obs, ant, txt) -> sedeCambio(txt));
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
            cmbMarca.setItems(FXCollections.observableArrayList(c.get(1)));

            sedeIds.clear();
            List<String> nombresSedes = new ArrayList<>();
            for (Catalogo s : c.get(2)) {
                sedeIds.put(s.nombre(), s.id());
                nombresSedes.add(s.nombre());
            }
            ponerItems(cmbSede, nombresSedes);

            cmbEstadoFisico.setItems(FXCollections.observableArrayList(c.get(3)));
            // La BAJA y la RECUPERACION se hacen con sus botones en la lista de equipos (cierran y
            // reabren la asignacion). Aqui no se ofrece "Fuera de servicio"; si el equipo YA esta de
            // baja se muestra bloqueado, para poder editar sus demas datos sin sacarlo de baja.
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
        if (id == null) ponerItems(cmbUbicacion, List.of());
        else cargarUbicaciones(id);
    }

    private void cargarUbicaciones(int sedeId) {
        Task<List<Catalogo>> task = new Task<>() {
            @Override protected List<Catalogo> call() throws Exception {
                return service.ubicacionesPorSede(sedeId);
            }
        };
        task.setOnSucceeded(ev -> {
            if (!Objects.equals(sedeSolicitada, sedeId)) return;   // el usuario ya cambio de sede
            List<String> nombres = new ArrayList<>();
            for (Catalogo u : task.getValue()) nombres.add(u.nombre());
            ponerItems(cmbUbicacion, nombres);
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
        seleccionar(cmbMarca, e.marcaId());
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
            computo = boxComputo.isVisible() ? leerComputo() : null;   // no es PC -> sin datos de computo
        } catch (IllegalArgumentException ex) {
            mostrarError(ex.getMessage());
            return;
        }

        Equipo e = new Equipo(
                equipoEditado == null ? null : equipoEditado.id(),
                txtCodigo.getText(),
                idDe(cmbTipo), null,
                idDe(cmbMarca), null,
                txtModelo.getText(),
                txtSerie.getText(),
                txtHostname.getText(),
                txtMac.getText(),
                txtIp.getText(),
                null, textoDe(cmbUbicacion),            // ubicacionId, ubicacion (texto)
                textoDe(cmbSede),                       // sede (texto): el repository busca o crea ambas
                idDe(cmbEstadoFisico), null,
                idDe(cmbEstadoFuncional), null,
                chkRequiereAtencion.isSelected(),
                dpLevantamiento.getValue(),
                null,   // fecha de compra: ya no se captura
                null,   // garantía hasta: ya no se captura
                txtAccesorios.getText(),
                txtObservaciones.getText(),
                null, null, null,                       // responsable, departamento, levantadoPor: solo lectura
                computo);

        // Si el equipo tenia datos de computo y ya no los tendra (cambio a un tipo que no es PC, o
        // se vaciaron), se pide confirmacion: al guardar se borran de la base de datos.
        if (equipoEditado != null && equipoEditado.computo() != null && computo == null) {
            Alert conf = new Alert(Alert.AlertType.CONFIRMATION,
                    "Esta computadora tiene datos de cómputo (CPU, RAM, disco, sistema operativo...) y al guardar "
                  + "se borrarán.\n\n¿Continuar?", ButtonType.YES, ButtonType.NO);
            conf.setHeaderText("Se borrarán los datos de cómputo");
            if (conf.showAndWait().orElse(ButtonType.NO) != ButtonType.YES) return;
        }

        // Username (correo) del usuario logueado; si es null el equipo se asocia al primer empleado
        final String usernameActual = SesionActual.getUsername();
        ocupado = true;

        Task<Void> task = new Task<>() {
            @Override protected Void call() throws Exception {
                service.guardar(e, usernameActual);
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
}