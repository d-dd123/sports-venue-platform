package com.sportsvenue.venue.venue.constant;

import java.util.List;
import java.util.Set;

/**
 * 运动类型固定枚举常量。
 */
public final class SportType {

    public static final String BADMINTON = "BADMINTON";
    public static final String BASKETBALL = "BASKETBALL";
    public static final String FOOTBALL = "FOOTBALL";
    public static final String TENNIS = "TENNIS";
    public static final String TABLE_TENNIS = "TABLE_TENNIS";
    public static final String SWIMMING = "SWIMMING";
    public static final String FITNESS = "FITNESS";
    public static final String OTHER = "OTHER";

    public static final List<String> ORDERED_ALL = List.of(
            BADMINTON,
            BASKETBALL,
            FOOTBALL,
            TENNIS,
            TABLE_TENNIS,
            SWIMMING,
            FITNESS,
            OTHER
    );

    public static final Set<String> ALL = Set.copyOf(ORDERED_ALL);

    private SportType() {
    }
}
