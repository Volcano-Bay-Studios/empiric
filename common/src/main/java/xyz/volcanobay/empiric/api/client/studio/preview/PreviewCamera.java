package xyz.volcanobay.empiric.api.client.studio.preview;

import org.joml.Vector3f;

/**
 * The Preview's orbit camera. It circles a target point, in blocks from the part's corner.
 */
public interface PreviewCamera {

    /**
     * The point the camera circles, in blocks. Changing the vector moves the camera.
     */
    Vector3f target();

    /**
     * The turn around the target, in degrees.
     */
    float yaw();

    void yaw(float degrees);

    /**
     * The tilt above the target, in degrees from -89 to 89.
     */
    float pitch();

    void pitch(float degrees);

    /**
     * How far the camera is from the target, in blocks.
     */
    float distance();

    void distance(float blocks);
}
