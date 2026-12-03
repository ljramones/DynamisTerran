module org.dynamisengine.terrain.meshforge {
    requires org.dynamisengine.terrain.api;
    requires org.dynamisengine.terrain.core;
    requires org.dynamisengine.meshforge;
    requires org.dynamisengine.meshforge.loader;
    requires transitive org.dynamisengine.meshforge.runtime;

    exports org.dynamisengine.terrain.meshforge;
    exports org.dynamisengine.terrain.meshforge.road;
    exports org.dynamisengine.terrain.meshforge.foliage;
}
