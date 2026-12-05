package org.dynamisengine.terrain.core.lod;

import org.dynamisengine.vectrix.geometry.FrustumIntersection;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.dynamisengine.vectrix.core.Vector3f;
import org.dynamisengine.vectrix.core.Matrix4f;
import org.junit.jupiter.api.Test;

class Matrix4fTest {

    private static final float EPSILON = 1e-5f;

    @Test
    void identityMatrixDiagonalOnes() {
        final Matrix4f id = new Matrix4f();
        for (int i = 0; i < 4; i++) {
            for (int j = 0; j < 4; j++) {
                assertEquals(i == j ? 1f : 0f, id.get(i, j), EPSILON);
            }
        }
    }

    @Test
    void perspectiveNearPlaneMapsCorrectly() {
        final float fov = (float) Math.toRadians(90.0);
        final float near = 0.1f;
        final float far = 100f;
        final Matrix4f p = new Matrix4f().setPerspective(fov, 1.0f, near, far);

        // m[0][0] = f/aspect = 1/tan(45deg)/1 = 1.0
        assertEquals(1.0f, p.get(0, 0), EPSILON);
        // m[1][1] = f = 1/tan(45deg) = 1.0
        assertEquals(1.0f, p.get(1, 1), EPSILON);
        // m[2][3] = -1 (perspective divide)
        assertEquals(-1f, p.get(2, 3), EPSILON);
    }

    @Test
    void perspectiveAspectRatioScalesX() {
        final float fov = (float) Math.toRadians(90.0);
        final Matrix4f wide = new Matrix4f().setPerspective(fov, 2.0f, 0.1f, 100f);
        final Matrix4f square = new Matrix4f().setPerspective(fov, 1.0f, 0.1f, 100f);
        // Wider aspect → smaller m[0][0]
        assertEquals(square.get(0, 0) / 2f, wide.get(0, 0), EPSILON);
    }

    @Test
    void lookAtDownNegativeZProducesExpectedViewMatrix() {
        final Matrix4f view = new Matrix4f().setLookAt(
            0f, 0f, 0f, 0f, 0f, -1f, 0f, 1f, 0f);

        // Right vector = (1,0,0), Up = (0,1,0), Forward stored as -f = (0,0,1)
        assertEquals(1f, view.get(0, 0), EPSILON);
        assertEquals(0f, view.get(0, 1), EPSILON);
        assertEquals(0f, view.get(1, 0), EPSILON);
        assertEquals(1f, view.get(1, 1), EPSILON);
        // -f.z = -(-1) = 1
        assertEquals(1f, view.get(2, 2), EPSILON);
    }

    @Test
    void multiplyIdentityTimesMatrixEqualsMatrix() {
        final float fov = (float) Math.toRadians(60.0);
        final Matrix4f m = new Matrix4f().setPerspective(fov, 1.5f, 1f, 500f);
        final Matrix4f result = new Matrix4f().mul(m);
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertEquals(m.get(r, c), result.get(r, c), EPSILON);
            }
        }
    }

    @Test
    void multiplyMatrixTimesIdentityEqualsMatrix() {
        final float fov = (float) Math.toRadians(60.0);
        final Matrix4f m = new Matrix4f().setPerspective(fov, 1.5f, 1f, 500f);
        final Matrix4f result = m.mul(new Matrix4f(), new Matrix4f());
        for (int r = 0; r < 4; r++) {
            for (int c = 0; c < 4; c++) {
                assertEquals(m.get(r, c), result.get(r, c), EPSILON);
            }
        }
    }

    @Test
    void multiplyAssociativity() {
        final Matrix4f a = new Matrix4f().setPerspective((float) Math.toRadians(90.0), 1f, 0.1f, 100f);
        final Matrix4f b = new Matrix4f().setLookAt(
            5f, 3f, 5f, 0f, 0f, 0f, 0f, 1f, 0f);
        final Matrix4f c = new Matrix4f().setLookAt(
            0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f);

        final Matrix4f abThenC = new Matrix4f(a).mul(b).mul(c);
        final Matrix4f aThenBc = a.mul(new Matrix4f(b).mul(c), new Matrix4f());

        for (int r = 0; r < 4; r++) {
            for (int c2 = 0; c2 < 4; c2++) {
                assertEquals(abThenC.get(r, c2), aThenBc.get(r, c2), 1e-3f);
            }
        }
    }

    @Test
    void perspectiveTimesLookAtProducesValidViewProjection() {
        final Matrix4f proj = new Matrix4f().setPerspective((float) Math.toRadians(90.0), 1.0f, 0.1f, 100f);
        final Matrix4f view = new Matrix4f().setLookAt(
            0f, 0f, 5f, 0f, 0f, 0f, 0f, 1f, 0f);
        final Matrix4f vp = proj.mul(view);

        // The result should be a valid VP matrix: perspective divide row is non-trivial
        // m[2][3] should be -1 from the perspective matrix contribution
        assertEquals(-1f, vp.get(2, 3), EPSILON);
    }

    @Test
    void rotatedTranslatedViewAndAsymmetricProjectionMatchLegacyValues() {
        final Matrix4f projection = new Matrix4f().setPerspective((float) Math.toRadians(70), 1.6f, 0.5f, 200f);
        final Matrix4f view = new Matrix4f().setLookAt(7f, 3f, 5f, 1f, 2f, -3f, 0f, 1f, 0f);

        // The old get(r,c) indexed column-major data as r*4+c. Its multiply(view, projection)
        // therefore produced the clip transform that Vectrix calls projection.mul(view).
        final float[] clip = {
            0.714074f, -0.08526363f, -0.6000149f, -0.59702235f,
            0f, 1.4210604f, -0.10000249f, -0.099503726f,
            -0.53555554f, -0.11368484f, -0.8000199f, -0.7960298f,
            -2.3207405f, -3.097912f, 7.4977045f, 8.457816f
        };
        final Matrix4f viewProjection = projection.mul(view, new Matrix4f());
        assertArrayEquals(clip, viewProjection.get(new float[16]), EPSILON);
        final FrustumIntersection frustum = new FrustumIntersection(viewProjection);
        assertTrue(frustum.testSphere(new Vector3f(1f, 2f, -3f), 0.1f));
        assertFalse(frustum.testSphere(new Vector3f(13f, 4f, 13f), 0.1f));

        // Golden output of the old multiply(projection, view), in its original argument order.
        final float[] reverse = {
            0.714074f, -0.053289767f, 0.53289765f, 0f,
            0f, 1.4210604f, 0.14210606f, 0f,
            3.2030075f, 2.2491834f, 7.6577964f, -1f,
            0.6015038f, 0.07980248f, -0.79802483f, 0f
        };
        assertArrayEquals(reverse, view.mul(projection).get(new float[16]), EPSILON);
    }

    @Test
    void lookAtTranslatesEyePosition() {
        final Matrix4f view = new Matrix4f().setLookAt(
            10f, 0f, 0f, 10f, 0f, -1f, 0f, 1f, 0f);

        // Translation component: -dot(right, eye) should be -10
        assertEquals(-10f, view.get(3, 0), EPSILON);
    }
}
