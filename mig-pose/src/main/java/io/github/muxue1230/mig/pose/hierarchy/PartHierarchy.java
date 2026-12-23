package io.github.muxue1230.mig.pose.hierarchy;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Named bone/part pivot tree supporting parent-child transform composition and
 * {@link PoseStack} / {@link Matrix4f} evaluation.
 */
public final class PartHierarchy {
    private static final PartHierarchy DEFAULT_WEAPON = createDefaultWeaponHierarchy();

    private final Map<String, BoneNode> bonesByName;
    private final List<BoneNode> topologicalOrder;

    private PartHierarchy(Map<String, BoneNode> bonesByName, List<BoneNode> topologicalOrder) {
        this.bonesByName = Collections.unmodifiableMap(bonesByName);
        this.topologicalOrder = List.copyOf(topologicalOrder);
    }

    public static PartHierarchy defaultWeaponHierarchy() {
        return DEFAULT_WEAPON;
    }

    public static PartHierarchy of(List<BoneNode> nodes) {
        Objects.requireNonNull(nodes, "nodes");
        Map<String, BoneNode> raw = new LinkedHashMap<>();
        for (BoneNode node : nodes) {
            if (raw.put(node.name(), node) != null) {
                throw new IllegalArgumentException("Duplicate bone name: " + node.name());
            }
        }
        for (BoneNode node : nodes) {
            if (node.parent() != null && !raw.containsKey(node.parent())) {
                throw new IllegalArgumentException("Bone '" + node.name() + "' references missing parent '" + node.parent() + "'");
            }
        }

        List<BoneNode> ordered = new ArrayList<>(nodes.size());
        Set<String> visited = new HashSet<>();
        Set<String> visiting = new HashSet<>();
        for (BoneNode node : nodes) {
            visitTopo(node, raw, visiting, visited, ordered);
        }
        Map<String, BoneNode> orderedMap = new LinkedHashMap<>();
        for (BoneNode node : ordered) {
            orderedMap.put(node.name(), node);
        }
        return new PartHierarchy(orderedMap, ordered);
    }

    private static void visitTopo(
            BoneNode node,
            Map<String, BoneNode> raw,
            Set<String> visiting,
            Set<String> visited,
            List<BoneNode> out
    ) {
        if (visited.contains(node.name())) {
            return;
        }
        if (!visiting.add(node.name())) {
            throw new IllegalArgumentException("Cyclic bone hierarchy involving '" + node.name() + "'");
        }
        if (node.parent() != null) {
            visitTopo(raw.get(node.parent()), raw, visiting, visited, out);
        }
        visiting.remove(node.name());
        visited.add(node.name());
        out.add(node);
    }

    public Optional<BoneNode> bone(String name) {
        return Optional.ofNullable(bonesByName.get(name));
    }

    public boolean hasBone(String name) {
        return bonesByName.containsKey(name);
    }

    public List<BoneNode> bones() {
        return topologicalOrder;
    }

    public Map<String, BoneNode> boneMap() {
        return bonesByName;
    }

    /**
     * Evaluates parent-child world transforms for every bone in this hierarchy.
     */
    public Map<String, EvaluatedBone> evaluate(Map<String, Transform6D> localTransforms) {
        Objects.requireNonNull(localTransforms, "localTransforms");
        Map<String, EvaluatedBone> result = new LinkedHashMap<>(topologicalOrder.size());
        Map<String, Matrix4f> matrices = new HashMap<>(topologicalOrder.size());

        for (BoneNode node : topologicalOrder) {
            Transform6D local = localTransforms.getOrDefault(node.name(), Transform6D.IDENTITY);
            Matrix4f localMat = new Matrix4f();
            local.applyAroundPivot(localMat, node.pivotX(), node.pivotY(), node.pivotZ());

            Matrix4f worldMat;
            if (node.parent() == null) {
                worldMat = localMat;
            } else {
                Matrix4f parentMat = matrices.get(node.parent());
                worldMat = new Matrix4f(parentMat).mul(localMat);
            }
            matrices.put(node.name(), worldMat);
            Vector3f transformedPivot = worldMat.transformPosition(
                    new Vector3f(node.pivotX(), node.pivotY(), node.pivotZ())
            );
            result.put(node.name(), new EvaluatedBone(node, local, new Matrix4f(worldMat), transformedPivot));
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Applies the full ancestor chain for {@code boneName} onto {@code poseStack}.
     */
    public void applyToPoseStack(
            PoseStack poseStack,
            String boneName,
            Map<String, Transform6D> localTransforms
    ) {
        Objects.requireNonNull(poseStack, "poseStack");
        Objects.requireNonNull(boneName, "boneName");
        Objects.requireNonNull(localTransforms, "localTransforms");
        BoneNode target = bonesByName.get(boneName);
        if (target == null) {
            throw new IllegalArgumentException("Unknown bone: " + boneName);
        }

        List<BoneNode> chain = new ArrayList<>();
        BoneNode cur = target;
        while (cur != null) {
            chain.add(cur);
            cur = cur.parent() != null ? bonesByName.get(cur.parent()) : null;
        }
        for (int i = chain.size() - 1; i >= 0; i--) {
            BoneNode b = chain.get(i);
            Transform6D local = localTransforms.getOrDefault(b.name(), Transform6D.IDENTITY);
            local.applyAroundPivot(poseStack, b.pivotX(), b.pivotY(), b.pivotZ());
        }
    }

    public record EvaluatedBone(
            BoneNode node,
            Transform6D localTransform,
            Matrix4f worldMatrix,
            Vector3f worldPivot
    ) {
        public Matrix4f copyWorldMatrix() {
            return new Matrix4f(worldMatrix);
        }

        public Vector3f transformPoint(float x, float y, float z) {
            return worldMatrix.transformPosition(new Vector3f(x, y, z));
        }
    }

    private static PartHierarchy createDefaultWeaponHierarchy() {
        return of(List.of(
                new BoneNode(BoneNode.RECEIVER, null, 0.0f, 0.0f, 0.0f),
                new BoneNode(BoneNode.BARREL, BoneNode.RECEIVER, 0.0f, 0.04f, -0.35f),
                new BoneNode(BoneNode.BOLT, BoneNode.RECEIVER, 0.0f, 0.05f, 0.02f),
                new BoneNode(BoneNode.CHARGING_HANDLE, BoneNode.BOLT, 0.02f, 0.06f, 0.06f),
                new BoneNode(BoneNode.TRIGGER, BoneNode.RECEIVER, 0.0f, -0.04f, 0.05f),
                new BoneNode(BoneNode.MAGAZINE, BoneNode.RECEIVER, 0.0f, -0.08f, -0.05f),
                new BoneNode(BoneNode.OPTIC, BoneNode.RECEIVER, 0.0f, 0.09f, 0.0f),
                new BoneNode(BoneNode.MUZZLE, BoneNode.BARREL, 0.0f, 0.04f, -0.55f),
                new BoneNode(BoneNode.UNDERBARREL, BoneNode.BARREL, 0.0f, -0.02f, -0.25f),
                new BoneNode(BoneNode.HAND_R, BoneNode.RECEIVER, 0.04f, -0.09f, 0.14f),
                new BoneNode(BoneNode.HAND_L, BoneNode.RECEIVER, -0.05f, -0.06f, -0.20f)
        ));
    }
}
