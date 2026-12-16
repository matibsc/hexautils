package dev.matibsc.hexautils.entity.titan;

interface TitanAbility {
    byte type();
    void beforeMovement(long elapsed);
    void afterMovement(long elapsed);
    boolean finished(long elapsed);
    default void cancel() {}
}
