package org.dynamisengine.terrain.core.lod;

import org.dynamisengine.vectrix.geometry.FrustumIntersection;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.dynamisengine.vectrix.core.Vector3f;
import org.dynamisengine.vectrix.core.Matrix4f;
import org.junit.jupiter.api.Test;

class FrustumTest {

    @Test
    void orthographicDepthKeepsNearAndFarContacts() {
        var projection = new Matrix4f().setOrtho(-5f, 5f, -5f, 5f, 2f, 8f);
        var frustum = new FrustumIntersection(projection);
        assertTrue(frustum.testSphere(new Vector3f(0f, 0f, -1.5f), 0.51f));
        assertFalse(frustum.testSphere(new Vector3f(0f, 0f, -1.5f), 0.49f));
        assertTrue(frustum.testSphere(new Vector3f(0f, 0f, -8.5f), 0.51f));
        assertFalse(frustum.testSphere(new Vector3f(0f, 0f, -8.5f), 0.49f));
    }

    @Test
    void aabbFullyInsideFrustumIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testAab(new Vector3f(-1f, -1f, -1f), new Vector3f(1f, 1f, 1f)));
    }

    @Test
    void aabbFullyOutsideLeftPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(-20f, -1f, -1f), new Vector3f(-15f, 1f, 1f)));
    }

    @Test
    void aabbFullyOutsideRightPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(15f, -1f, -1f), new Vector3f(20f, 1f, 1f)));
    }

    @Test
    void aabbFullyOutsideBottomPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(-1f, -20f, -1f), new Vector3f(1f, -15f, 1f)));
    }

    @Test
    void aabbFullyOutsideTopPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(-1f, 15f, -1f), new Vector3f(1f, 20f, 1f)));
    }

    @Test
    void aabbFullyOutsideNearPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(-1f, -1f, -20f), new Vector3f(1f, 1f, -15f)));
    }

    @Test
    void aabbFullyOutsideFarPlane() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(new Vector3f(-1f, -1f, 15f), new Vector3f(1f, 1f, 20f)));
    }

    @Test
    void aabbStraddlingFrustumEdgeIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testAab(new Vector3f(8f, -1f, -1f), new Vector3f(12f, 1f, 1f)));
    }

    @Test
    void sphereFullyInsideIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testSphere(new Vector3f(0f, 0f, 0f), 2f));
    }

    @Test
    void sphereFullyOutsideDoesNotIntersect() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testSphere(new Vector3f(25f, 0f, 0f), 2f));
    }

    @Test
    void sphereTouchingFrustumBoundaryIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testSphere(new Vector3f(11f, 0f, 0f), 1.5f));
    }

    @Test
    void largeAabbContainingEntireFrustumIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testAab(new Vector3f(-100f, -100f, -100f), new Vector3f(100f, 100f, 100f)));
    }

    @Test
    void zeroSizeAabbAtOriginInsideFrustumIntersects() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertTrue(frustum.testAab(new Vector3f(0f, 0f, 0f), new Vector3f(0f, 0f, 0f)));
    }

    @Test
    void veryFarAabbBeyondFarPlaneDoesNotIntersect() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f().scaling(0.1f));
        assertFalse(frustum.testAab(
            new Vector3f(1000f, 1000f, 1000f), new Vector3f(2000f, 2000f, 2000f)));
    }

    @Test
    void frustumFromIdentityMatrix() {
        final FrustumIntersection frustum = new FrustumIntersection(new Matrix4f());
        // Identity clip space: x,y,z in [-1,1]. Points inside should intersect.
        assertTrue(frustum.testAab(new Vector3f(-0.5f, -0.5f, -0.5f), new Vector3f(0.5f, 0.5f, 0.5f)));
        // Points far outside should not intersect.
        assertFalse(frustum.testAab(new Vector3f(10f, 10f, 10f), new Vector3f(20f, 20f, 20f)));
    }

    @Test
    void frustumFromPerspectiveLookAtCombination() {
        final float fov = (float) Math.toRadians(90.0);
        final Matrix4f proj = new Matrix4f().setPerspective(fov, 1.0f, 0.1f, 100f);
        final Matrix4f view = new Matrix4f().setLookAt(
            0f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f);
        final Matrix4f viewProj = proj.mul(view);
        final FrustumIntersection frustum = new FrustumIntersection(viewProj);

        // Point directly in front of camera, within frustum
        assertTrue(frustum.testAab(
            new Vector3f(-1f, -1f, -10f), new Vector3f(1f, 1f, -5f)));

        // Point behind camera should be culled
        assertFalse(frustum.testAab(
            new Vector3f(-1f, -1f, 5f), new Vector3f(1f, 1f, 10f)));

        // Point beyond far plane should be culled
        assertFalse(frustum.testAab(
            new Vector3f(-1f, -1f, -200f), new Vector3f(1f, 1f, -150f)));
    }

    @Test
    void infiniteFrustumAcceptsEverything() {
        final FrustumIntersection frustum = new FrustumIntersection();
        assertTrue(frustum.testAab(
            new Vector3f(-99999f, -99999f, -99999f), new Vector3f(99999f, 99999f, 99999f)));
        assertTrue(frustum.testSphere(new Vector3f(50000f, 50000f, 50000f), 1f));
    }
}
