package dev.matibsc.hexautils.area;

public record AreaPermissions(boolean throwEnderPearl, boolean buildBlocks, boolean breakBlocks) {
    public static final AreaPermissions ALLOW_ALL = new AreaPermissions(true, true, true);
    public enum Rule { THROW_ENDER_PEARL, BUILD_BLOCKS, BREAK_BLOCKS }
    public boolean allows(Rule rule) {
        return switch (rule) {
            case THROW_ENDER_PEARL -> throwEnderPearl;
            case BUILD_BLOCKS -> buildBlocks;
            case BREAK_BLOCKS -> breakBlocks;
        };
    }
    public AreaPermissions with(Rule rule, boolean enabled) {
        return new AreaPermissions(rule == Rule.THROW_ENDER_PEARL ? enabled : throwEnderPearl,
                rule == Rule.BUILD_BLOCKS ? enabled : buildBlocks, rule == Rule.BREAK_BLOCKS ? enabled : breakBlocks);
    }
}
