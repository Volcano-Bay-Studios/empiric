package xyz.volcanobay.empiric.system;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import xyz.volcanobay.empiric.api.move.SubLevelSpace;
import xyz.volcanobay.empiric.api.oct.OctPos;

/**
 * The Sable side of {@link xyz.volcanobay.empiric.api.move.SubLevelSpace}. Only loaded when Sable is installed.
 */
@ApiStatus.Internal
public final class SableSpace {

    private SableSpace() {
    }

    @Nullable
    public static OctPos toWorld(Level level, OctPos pos) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, pos.pos());
        if (subLevel == null) {
            return null;
        }
        Vector3d centre = new Vector3d((pos.getLongX() + 0.5) / 2, (pos.getLongY() + 0.5) / 2, (pos.getLongZ() + 0.5) / 2);
        subLevel.logicalPose().transformPosition(centre);
        return new OctPos((long) Math.floor(centre.x * 2), (long) Math.floor(centre.y * 2), (long) Math.floor(centre.z * 2));
    }

    @Nullable
    public static SubLevelSpace.Frame frame(Level level, BlockPos pos) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, pos);
        if (subLevel == null) {
            return null;
        }
        Pose3dc pose = subLevel.logicalPose();
        return new SubLevelSpace.Frame() {
            @Override
            public Vector3d toWorld(Vector3d position) {
                return pose.transformPosition(position);
            }

            @Override
            public Vector3d toPlot(Vector3d position) {
                return pose.transformPositionInverse(position);
            }

            @Override
            public Vector3d directionToWorld(Vector3d direction) {
                return pose.transformNormal(direction);
            }
        };
    }

    public static Vector3d directionToWorld(Level level, OctPos pos, Vector3d direction) {
        SubLevel subLevel = Sable.HELPER.getContaining(level, pos.pos());
        return subLevel == null ? direction : subLevel.logicalPose().transformNormal(direction);
    }
}
