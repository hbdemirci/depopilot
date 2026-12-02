package com.depopilot.server.warehouse;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Raf lokasyonu. Kod biçimi {@code <koridor>-<raf>-<seviye>}, ör. {@code C-07-3}.
 * {@code x}, {@code y} metre cinsinden depo içi koordinatlardır (toplama rotası için).
 */
@Entity
@Table(name = "location")
public class Location {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 16)
    private String code;

    @Column(nullable = false, length = 1)
    private String aisle;

    @Column(nullable = false)
    private int bay;

    @Column(nullable = false)
    private int level;

    @Column(nullable = false)
    private double x;

    @Column(nullable = false)
    private double y;

    protected Location() {
    }

    public Location(String aisle, int bay, int level, double x, double y) {
        this.aisle = aisle;
        this.bay = bay;
        this.level = level;
        this.x = x;
        this.y = y;
        this.code = codeOf(aisle, bay, level);
    }

    public static String codeOf(String aisle, int bay, int level) {
        return "%s-%02d-%d".formatted(aisle, bay, level);
    }

    public Long getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getAisle() {
        return aisle;
    }

    public int getBay() {
        return bay;
    }

    public int getLevel() {
        return level;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }
}
