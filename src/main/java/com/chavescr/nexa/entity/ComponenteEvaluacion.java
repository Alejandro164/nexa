package com.chavescr.nexa.entity;

import com.chavescr.nexa.dto.NombresRubros;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Componente de evaluación de una dirección: cuánto vale cada rubro (trabajo cotidiano, tareas, proyecto,
 * pruebas y asistencia) en la nota del período. Cada materia tiene uno asignado y toma sus porcentajes;
 * al cambiar un porcentaje, todas las materias del componente se calculan con el valor nuevo. Cada componente
 * puede además renombrar sus rubros (columnas nombre_*; null = nombre predeterminado) y elegirles un emoji
 * (columnas emoji_*; null = el emoji de la institución).
 * Reemplaza a la antigua distribución porcentual por materia y período.
 */
@Entity
@Table(name = "componentes_evaluacion", uniqueConstraints = {
        @UniqueConstraint(name = "uk_componente_evaluacion_direccion_nombre", columnNames = { "direccion_id", "nombre" })
})
public class ComponenteEvaluacion {

    /** Pesos que se usan si una materia no tuviera componente: cotidiano, tareas, proyecto, pruebas, asistencia. */
    public static final int[] PESOS_POR_DEFECTO = { 40, 15, 20, 20, 5 };

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "direccion_id", nullable = false)
    private Direccion direccion;

    @Column(nullable = false, length = 60)
    private String nombre;

    /** Referencia al reglamento o a qué asignaturas aplica, por ejemplo "Art. 41 a)". */
    @Column(length = 160)
    private String descripcion;

    /** Porcentaje del cupo 2. La columna sigue llamándose cotidiano porque así la lee la nota. */
    @Column(name = "cotidiano", nullable = false)
    private Integer componente2 = 0;

    @Column(name = "tareas", nullable = false)
    private Integer componente3 = 0;

    @Column(name = "proyecto", nullable = false)
    private Integer componente4 = 0;

    @Column(name = "pruebas", nullable = false)
    private Integer componente5 = 0;

    @Column(nullable = false)
    private Integer asistencia = 0;

    /** Porcentajes de los cupos 6 y 7. */
    @Column(name = "componente5")
    private Integer componente6 = 0;

    @Column(name = "componente6")
    private Integer componente7 = 0;

    /** Nombre que escribió el usuario en los cupos 2 a 7. La asistencia no guarda nombre: siempre es Asistencia. */
    @Column(name = "nombre_componente2", length = 60)
    private String nombreComponente2;

    @Column(name = "nombre_componente3", length = 60)
    private String nombreComponente3;

    @Column(name = "nombre_componente4", length = 60)
    private String nombreComponente4;

    @Column(name = "nombre_componente5", length = 60)
    private String nombreComponente5;

    @Column(name = "nombre_componente6", length = 60)
    private String nombreComponente6;

    @Column(name = "nombre_componente7", length = 60)
    private String nombreComponente7;

    @Column(name = "emoji_cotidiano", length = 16)
    private String emojiComponente2;

    @Column(name = "emoji_tareas", length = 16)
    private String emojiComponente3;

    @Column(name = "emoji_proyecto", length = 16)
    private String emojiComponente4;

    @Column(name = "emoji_pruebas", length = 16)
    private String emojiComponente5;

    @Column(name = "emoji_asistencia", length = 16)
    private String emojiAsistencia;

    @Column(name = "emoji_componente5", length = 16)
    private String emojiComponente6;

    @Column(name = "emoji_componente6", length = 16)
    private String emojiComponente7;

    @Column(nullable = false)
    private Integer orden = 0;

    @Column(nullable = false)
    private Boolean activo = true;

    /** Pesos en el orden que usan los cálculos de notas: cotidiano, tareas, proyecto, pruebas, asistencia. */
    public int[] pesos() {
        return new int[] { valor(componente2), valor(componente3), valor(componente4), valor(componente5), valor(asistencia) };
    }

    public int getTotal() {
        return valor(componente2) + valor(componente3) + valor(componente4) + valor(componente5) + valor(componente6)
                + valor(componente7) + valor(asistencia);
    }

    /** Nombres de los rubros de este componente, con el predeterminado en los que no se renombraron. */
    public NombresRubros getNombresRubros() {
        return new NombresRubros(nombreComponente2, nombreComponente3, nombreComponente4, nombreComponente5, null,
                emojiComponente2, emojiComponente3, emojiComponente4, emojiComponente5, emojiAsistencia);
    }

    private static int valor(Integer numero) {
        return numero == null ? 0 : numero;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Direccion getDireccion() {
        return direccion;
    }

    public void setDireccion(Direccion direccion) {
        this.direccion = direccion;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getDescripcion() {
        return descripcion;
    }

    public void setDescripcion(String descripcion) {
        this.descripcion = descripcion;
    }

    public Integer getComponente2() {
        return componente2;
    }

    public void setComponente2(Integer componente2) {
        this.componente2 = componente2;
    }

    public Integer getComponente3() {
        return componente3;
    }

    public void setComponente3(Integer componente3) {
        this.componente3 = componente3;
    }

    public Integer getComponente4() {
        return componente4;
    }

    public void setComponente4(Integer componente4) {
        this.componente4 = componente4;
    }

    public Integer getComponente5() {
        return componente5;
    }

    public void setComponente5(Integer componente5) {
        this.componente5 = componente5;
    }

    public Integer getAsistencia() {
        return asistencia;
    }

    public void setAsistencia(Integer asistencia) {
        this.asistencia = asistencia;
    }

    public Integer getOrden() {
        return orden;
    }

    public void setOrden(Integer orden) {
        this.orden = orden;
    }

    public Boolean getActivo() {
        return activo;
    }

    public void setActivo(Boolean activo) {
        this.activo = activo;
    }

    public String getNombreComponente2() {
        return nombreComponente2;
    }

    public void setNombreComponente2(String nombreComponente2) {
        this.nombreComponente2 = nombreComponente2;
    }

    public String getNombreComponente3() {
        return nombreComponente3;
    }

    public void setNombreComponente3(String nombreComponente3) {
        this.nombreComponente3 = nombreComponente3;
    }

    public String getNombreComponente4() {
        return nombreComponente4;
    }

    public void setNombreComponente4(String nombreComponente4) {
        this.nombreComponente4 = nombreComponente4;
    }

    public String getNombreComponente5() {
        return nombreComponente5;
    }

    public void setNombreComponente5(String nombreComponente5) {
        this.nombreComponente5 = nombreComponente5;
    }

    public String getNombreComponente6() {
        return nombreComponente6;
    }

    public void setNombreComponente6(String nombreComponente6) {
        this.nombreComponente6 = nombreComponente6;
    }

    public String getNombreComponente7() {
        return nombreComponente7;
    }

    public void setNombreComponente7(String nombreComponente7) {
        this.nombreComponente7 = nombreComponente7;
    }

    public String getEmojiComponente2() {
        return emojiComponente2;
    }

    public void setEmojiComponente2(String emojiComponente2) {
        this.emojiComponente2 = emojiComponente2;
    }

    public String getEmojiComponente3() {
        return emojiComponente3;
    }

    public void setEmojiComponente3(String emojiComponente3) {
        this.emojiComponente3 = emojiComponente3;
    }

    public String getEmojiComponente4() {
        return emojiComponente4;
    }

    public void setEmojiComponente4(String emojiComponente4) {
        this.emojiComponente4 = emojiComponente4;
    }

    public String getEmojiComponente5() {
        return emojiComponente5;
    }

    public void setEmojiComponente5(String emojiComponente5) {
        this.emojiComponente5 = emojiComponente5;
    }

    public String getEmojiAsistencia() {
        return emojiAsistencia;
    }

    public void setEmojiAsistencia(String emojiAsistencia) {
        this.emojiAsistencia = emojiAsistencia;
    }

    public Integer getComponente6() {
        return componente6;
    }

    public void setComponente6(Integer componente6) {
        this.componente6 = componente6;
    }

    public Integer getComponente7() {
        return componente7;
    }

    public void setComponente7(Integer componente7) {
        this.componente7 = componente7;
    }

    public String getEmojiComponente6() {
        return emojiComponente6;
    }

    public void setEmojiComponente6(String emojiComponente6) {
        this.emojiComponente6 = emojiComponente6;
    }

    public String getEmojiComponente7() {
        return emojiComponente7;
    }

    public void setEmojiComponente7(String emojiComponente7) {
        this.emojiComponente7 = emojiComponente7;
    }
}
