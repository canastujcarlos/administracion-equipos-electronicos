package main.java.com.aliprinsa.administracion.gusto.util;

import java.text.Normalizer;
import java.util.List;
import java.util.function.Predicate;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.scene.control.ComboBox;
import javafx.util.StringConverter;

/**
 * Convierte un ComboBox en uno editable que filtra mientras se escribe
 * (sin distinguir mayúsculas ni tildes) y solo permite quedarse con un elemento de la lista.
 *
 * Uso:
 *   private ComboBusqueda<Catalogo> busqueda;
 *   busqueda = new ComboBusqueda<>(cmbEquipo);     // una vez, en initialize()
 *   busqueda.setElementos(lista);                  // cada vez que se cargan los datos
 *   Catalogo elegido = busqueda.seleccionado();    // al guardar (null si no eligió nada válido)
 *
 * El texto que se muestra y por el que se busca es el toString() del elemento.
 */
public final class ComboBusqueda<T> {

    private final ComboBox<T> combo;
    private final ObservableList<T> maestra = FXCollections.observableArrayList();
    private final FilteredList<T> filtrada = new FilteredList<>(maestra, t -> true);
    private boolean ajustando = false;

    public ComboBusqueda(ComboBox<T> combo) {
        this.combo = combo;
        combo.setEditable(true);
        combo.setItems(filtrada);
        combo.setConverter(new StringConverter<T>() {
            @Override public String toString(T t) { return texto(t); }
            @Override public T fromString(String s) { return buscarExacto(s); }
        });

        // Filtrar al escribir
        combo.getEditor().textProperty().addListener((obs, viejo, nuevo) -> alEscribir(nuevo));

        // Al salir del campo: si lo escrito coincide con un elemento se selecciona; si no, se limpia
        combo.getEditor().focusedProperty().addListener((obs, antes, ahora) -> {
            if (!ahora) confirmar();
        });
    }

    /** Reemplaza la lista completa de elementos. */
    public void setElementos(List<T> elementos) {
        ajustando = true;
        try {
            filtrada.setPredicate(t -> true);
            maestra.setAll(elementos);
            combo.getSelectionModel().clearSelection();
            combo.getEditor().clear();
        } finally {
            ajustando = false;
        }
    }

    /** Elemento elegido, o el que coincida exactamente con lo escrito; null si ninguno. */
    public T seleccionado() {
        T t = combo.getSelectionModel().getSelectedItem();
        if (t != null) return t;
        return buscarExacto(combo.getEditor().getText());
    }

    /** Agrega un elemento a la lista (p. ej. uno recién creado). No lo selecciona. */
    public void agregar(T elemento) {
        maestra.add(elemento);
    }

    /** Selecciona el primer elemento que cumpla la condición (p. ej. por id). false si no hay ninguno. */
    public boolean seleccionar(Predicate<T> condicion) {
        for (T t : maestra) {
            if (condicion.test(t)) {
                ajustando = true;
                try {
                    filtrada.setPredicate(x -> true);
                    combo.getSelectionModel().select(t);
                } finally {
                    ajustando = false;
                }
                return true;
            }
        }
        return false;
    }

    // ---------- interno ----------

    private void alEscribir(String nuevo) {
        if (ajustando) return;
        T sel = combo.getSelectionModel().getSelectedItem();
        // Si el texto es el de la selección, lo puso el propio combo: no filtrar
        if (sel != null && texto(sel).equals(nuevo)) return;

        Platform.runLater(() -> {
            ajustando = true;
            try {
                String escrito = combo.getEditor().getText();
                String f = normalizar(escrito);
                filtrada.setPredicate(t -> f.isEmpty() || normalizar(texto(t)).contains(f));

                // Al cambiar la lista, JavaFX puede borrar el texto: se restaura
                if (!escrito.equals(combo.getEditor().getText())) {
                    combo.getEditor().setText(escrito);
                    combo.getEditor().positionCaret(escrito.length());
                }

                if (filtrada.isEmpty()) {
                    combo.hide();
                } else if (!f.isEmpty() && combo.getEditor().isFocused() && !combo.isShowing()) {
                    combo.show();
                }
            } finally {
                ajustando = false;
            }
        });
    }

    private void confirmar() {
        T t = seleccionado();
        ajustando = true;
        try {
            filtrada.setPredicate(x -> true);
            if (t != null) {
                combo.getSelectionModel().select(t);
            } else {
                combo.getSelectionModel().clearSelection();
                combo.getEditor().clear();
            }
        } finally {
            ajustando = false;
        }
    }

    private T buscarExacto(String s) {
        if (s == null || s.isBlank()) return null;
        String n = normalizar(s);
        for (T t : maestra) {
            if (normalizar(texto(t)).equals(n)) return t;
        }
        return null;
    }

    private static String texto(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String normalizar(String s) {
        if (s == null) return "";
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase()
                .trim();
    }
}