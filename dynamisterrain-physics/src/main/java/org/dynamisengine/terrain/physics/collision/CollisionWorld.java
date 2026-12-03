package org.dynamisengine.terrain.physics.collision;

public interface CollisionWorld {
    /** Row-major elevations in metres. worldScale is the horizontal sample spacing in metres. */
    long createHeightfieldShape(int chunkX, int chunkZ, int width, int height, float[] heights, float worldScale);

    long createStaticBody(long shapeHandle, float worldOriginX, float worldOriginZ);

    void removeRigidBody(long rigidBodyHandle);

    void destroyShape(long shapeHandle);
}
