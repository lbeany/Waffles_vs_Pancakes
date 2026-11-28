package dev.redstonefps.core;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Fail-safe mixin plugin.
 *
 * <p>The mixin config uses {@code "required": false} and {@code defaultRequire: 0}, so a missing
 * target never crashes the game. On its own that would fail <em>silently</em>, leaving a feature
 * half-applied. This plugin closes that gap:
 * <ul>
 *   <li>{@link #shouldApplyMixin}: if a target class does not exist, skip the mixin and disable its
 *       feature with a warning.</li>
 *   <li>{@link #postApply}: after the mixin is applied, check every injector. A standard
 *       {@code @Inject} handler must now be called from the target class. A MixinExtras injector
 *       ({@code @WrapOperation}) is applied in a later pass, so for those we check that the target
 *       method still contains the call being wrapped. If a check fails (method renamed, signature
 *       changed, or another mod rewrote that code), the owning feature is disabled with a warning.</li>
 * </ul>
 * A disabled feature's handlers see {@link Feature#active()} == false and fall through to vanilla.
 */
public final class RedstoneFpsMixinPlugin implements IMixinConfigPlugin {
    private static final String INJECTION_PKG = "Lorg/spongepowered/asm/mixin/injection/";
    private static final String MIXINEXTRAS_PKG = "Lcom/llamalad7/mixinextras/injector/";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        try {
            MixinService.getService().getBytecodeProvider().getClassNode(targetClassName);
            return true;
        } catch (Throwable t) {
            Feature f = Feature.forMixin(mixinClassName);
            if (f != null) f.markBroken("target class " + targetClassName + " not found (" + t.getClass().getSimpleName() + ")");
            return false;
        }
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        Feature feature = Feature.forMixin(mixinClassName);
        if (feature == null) return;
        try {
            ClassNode mixinNode = mixinInfo.getClassNode(0);
            for (MethodNode handler : mixinNode.methods) {
                AnnotationNode standard = findAnnotation(handler, INJECTION_PKG);
                AnnotationNode extras = findAnnotation(handler, MIXINEXTRAS_PKG);
                boolean ok;
                if (extras != null) {
                    // MixinExtras injectors (@WrapOperation, ...) are applied in a late pass that runs
                    // after postApply, so verify statically: the target method exists and contains the
                    // call we want to wrap.
                    ok = targetCallExists(targetClass, extras);
                } else if (standard != null) {
                    // Standard injectors have been applied by now: the target must call the handler.
                    ok = isHandlerCalled(targetClass, handler.name);
                } else {
                    continue; // not an injector (shadow, accessor, helper)
                }
                if (!ok) {
                    feature.markBroken("injection '" + handler.name + "' from " + simpleName(mixinClassName)
                            + " found no target in " + targetClassName
                            + " (Minecraft changed, or another mod replaced that code)");
                }
            }
        } catch (Throwable t) {
            // Never let our own verification crash the game.
            feature.markBroken("could not verify " + simpleName(mixinClassName) + ": " + t);
        }
    }

    private static AnnotationNode findAnnotation(MethodNode m, String pkg) {
        for (List<AnnotationNode> list : List.of(
                m.visibleAnnotations == null ? List.<AnnotationNode>of() : m.visibleAnnotations,
                m.invisibleAnnotations == null ? List.<AnnotationNode>of() : m.invisibleAnnotations)) {
            for (AnnotationNode a : list) {
                if (a.desc.startsWith(pkg)) return a;
            }
        }
        return null;
    }

    /**
     * Mixin merges handlers under a decorated name such as {@code handler$zza000$redstonefps$onX};
     * a successful injection leaves a call to it in the target class.
     */
    private static boolean isHandlerCalled(ClassNode target, String handler) {
        String suffix = "$" + handler;
        for (MethodNode m : target.methods) {
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode call && call.owner.equals(target.name)
                        && (call.name.equals(handler) || call.name.endsWith(suffix))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * For an injector of the form {@code method = "name[desc]", at = @At(value = "INVOKE", target = "Lowner;name(desc)")}:
     * true if some selected target method contains that invoke instruction.
     */
    private static boolean targetCallExists(ClassNode target, AnnotationNode injector) {
        List<String> methodSelectors = stringList(annotationValue(injector, "method"));
        List<String> invokeTargets = new ArrayList<>();
        Object at = annotationValue(injector, "at");
        List<?> ats = at instanceof List<?> l ? l : (at == null ? List.of() : List.of(at));
        for (Object a : ats) {
            if (a instanceof AnnotationNode atNode) {
                Object t = annotationValue(atNode, "target");
                if (t instanceof String str) invokeTargets.add(str);
            }
        }
        if (methodSelectors.isEmpty() || invokeTargets.isEmpty()) return true; // nothing we can check
        for (MethodNode m : target.methods) {
            if (!selects(methodSelectors, m)) continue;
            for (AbstractInsnNode insn = m.instructions.getFirst(); insn != null; insn = insn.getNext()) {
                if (insn instanceof MethodInsnNode call) {
                    String sig = "L" + call.owner + ";" + call.name + call.desc;
                    if (invokeTargets.contains(sig)) return true;
                }
            }
        }
        return false;
    }

    private static boolean selects(List<String> selectors, MethodNode m) {
        for (String sel : selectors) {
            int paren = sel.indexOf('(');
            String name = paren < 0 ? sel : sel.substring(0, paren);
            if (!name.equals(m.name)) continue;
            if (paren < 0 || sel.substring(paren).equals(m.desc)) return true;
        }
        return false;
    }

    private static Object annotationValue(AnnotationNode a, String key) {
        if (a.values == null) return null;
        for (int i = 0; i + 1 < a.values.size(); i += 2) {
            if (key.equals(a.values.get(i))) return a.values.get(i + 1);
        }
        return null;
    }

    private static List<String> stringList(Object v) {
        List<String> out = new ArrayList<>();
        if (v instanceof String s) out.add(s);
        else if (v instanceof List<?> l) for (Object o : l) if (o instanceof String s) out.add(s);
        return out;
    }

    private static String simpleName(String cls) {
        return cls.substring(cls.lastIndexOf('.') + 1);
    }
}
