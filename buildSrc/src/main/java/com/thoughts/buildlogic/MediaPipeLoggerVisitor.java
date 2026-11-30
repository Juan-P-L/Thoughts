package com.thoughts.buildlogic;

import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/** Pinned MediaPipe factory repair: keep the ABI, use its existing no-op logger. */
public final class MediaPipeLoggerVisitor extends ClassVisitor {
  public static final String FACTORY = "com.google.mediapipe.tasks.core.logging.TasksStatsLoggerFactory";
  public static final String PREFIX = "com/google/mediapipe/tasks/core/logging/";
  public static final String ARGS = "(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;)";
  public static final String FACTORY_DESCRIPTOR = ARGS + "L" + PREFIX + "TasksStatsLogger;";
  private int methods;
  private int replacements;

  public MediaPipeLoggerVisitor(ClassVisitor next) { super(Opcodes.ASM9, next); }

  @Override public MethodVisitor visitMethod(int access, String name, String descriptor,
      String signature, String[] exceptions) {
    MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
    if (!name.equals("create") || !descriptor.equals(FACTORY_DESCRIPTOR)) return next;
    if ((access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) != (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC))
      throw new IllegalStateException("MediaPipe logger factory access changed");
    methods++;
    return new MethodVisitor(Opcodes.ASM9, next) {
      @Override public void visitMethodInsn(int opcode, String owner, String method,
          String desc, boolean isInterface) {
        if (opcode == Opcodes.INVOKESTATIC && owner.equals(PREFIX + "TasksStatsProtoLogger")
            && method.equals("create") && desc.equals(ARGS + "L" + PREFIX + "TasksStatsProtoLogger;")) {
          replacements++;
          super.visitMethodInsn(opcode, PREFIX + "TasksStatsDummyLogger", method,
              ARGS + "L" + PREFIX + "TasksStatsDummyLogger;", false);
        } else super.visitMethodInsn(opcode, owner, method, desc, isInterface);
      }
    };
  }

  @Override public void visitEnd() {
    if (methods != 1 || replacements != 1)
      throw new IllegalStateException("Pinned MediaPipe logger ABI changed: methods=" + methods
          + ", replacements=" + replacements);
    super.visitEnd();
  }
}
