package com.thoughts.buildlogic;

import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import org.junit.Test;
import org.objectweb.asm.*;
import static org.junit.Assert.*;

public class MediaPipeLoggerVisitorTest {
  private byte[] factory() throws IOException {
    try (ZipFile aar = new ZipFile(System.getProperty("mediapipe.aar"));
         ZipInputStream jar = new ZipInputStream(aar.getInputStream(aar.getEntry("classes.jar")))) {
      ZipEntry entry;
      while ((entry = jar.getNextEntry()) != null)
        if (entry.getName().equals(MediaPipeLoggerVisitor.FACTORY.replace('.', '/') + ".class"))
          return jar.readAllBytes();
    }
    throw new AssertionError("Pinned factory absent");
  }
  private byte[] transform(byte[] bytes) {
    ClassWriter writer = new ClassWriter(0);
    new ClassReader(bytes).accept(new MediaPipeLoggerVisitor(writer), 0);
    return writer.toByteArray();
  }
  @Test public void realPinnedAarPreservesFactoryAbiAndOnlyCallsDummy() throws Exception {
    byte[] output = transform(factory());
    int[] counts = new int[3];
    new ClassReader(output).accept(new ClassVisitor(Opcodes.ASM9) {
      @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
        if (name.equals("create") && desc.equals(MediaPipeLoggerVisitor.FACTORY_DESCRIPTOR)) counts[0]++;
        return new MethodVisitor(Opcodes.ASM9) {
          @Override public void visitMethodInsn(int opcode, String owner, String method, String descriptor, boolean itf) {
            if (owner.endsWith("TasksStatsDummyLogger") && method.equals("create")) {
              counts[1]++;
              assertEquals(MediaPipeLoggerVisitor.ARGS + "L" + MediaPipeLoggerVisitor.PREFIX + "TasksStatsDummyLogger;", descriptor);
            }
            if (owner.contains("ProtoLogger") || owner.contains("RemoteLogging")) counts[2]++;
          }
        };
      }
    }, 0);
    assertArrayEquals(new int[] {1, 1, 0}, counts);
    Path out = Path.of("build/reports/mediapipe/TasksStatsLoggerFactory.class");
    Files.createDirectories(out.getParent());
    Files.write(out, output);
  }
  @Test public void changedOrAlreadyTransformedCallFailsClosed() throws Exception {
    try { transform(transform(factory())); fail("Already transformed input must fail closed"); }
    catch (IllegalStateException expected) { assertTrue(expected.getMessage().contains("replacements=0")); }
  }
  @Test public void missingFactoryMethodFailsClosed() {
    ClassWriter writer = new ClassWriter(0);
    writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC, "Changed", null, "java/lang/Object", null);
    writer.visitEnd();
    try { transform(writer.toByteArray()); fail("Missing method must fail closed"); }
    catch (IllegalStateException expected) { assertTrue(expected.getMessage().contains("methods=0")); }
  }
}
