module org.dynamisengine.terrain.meshforge {
    requires org.dynamisengine.terrain.api;
    requires org.dynamisengine.terrain.core;
    requires transitive org.dynamisengine.meshforge;
    requires org.dynamisengine.meshforge.mgi;

    exports org.dynamisengine.terrain.meshforge;
    exports org.dynamisengine.terrain.meshforge.road;
    exports org.dynamisengine.terrain.meshforge.foliage;
}
