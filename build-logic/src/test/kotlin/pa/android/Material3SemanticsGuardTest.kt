package pa.android

import java.lang.reflect.InvocationTargetException
import org.junit.Assert.*
import org.junit.Test
import org.objectweb.asm.ClassReader
import org.objectweb.asm.ClassWriter
import org.objectweb.asm.Label
import org.objectweb.asm.Opcodes.*

class Material3SemanticsGuardTest {
    @Test fun detachedCallbacksAreIgnoredWhileAttachedAndReattachedCallbacksStillRun() {
        val original = childClass()
        val unpatched = instance(original)
        try {
            unpatched.apply()
            fail("The unpatched node must reproduce the detached ancestor traversal failure")
        } catch (error: InvocationTargetException) {
            assertEquals("visitAncestors called on an unattached node", error.cause?.message)
        }

        val writer = ClassWriter(ClassWriter.COMPUTE_FRAMES or ClassWriter.COMPUTE_MAXS)
        ClassReader(original).accept(Material3SemanticsGuard.visitor(writer), 0)
        val patched = instance(writer.toByteArray())
        patched.apply()
        assertEquals(0, patched.calls())
        patched.attach(true)
        patched.apply()
        assertEquals(1, patched.calls())
        patched.attach(false)
        patched.apply()
        assertEquals(1, patched.calls())
        patched.attach(true)
        patched.apply()
        assertEquals(2, patched.calls())
    }

    private class Node(private val value: Any, private val receiver: Class<*>) {
        fun apply() { value.javaClass.getMethod("applySemantics", receiver).invoke(value, null) }
        fun attach(attached: Boolean) { value.javaClass.getField("attached").setBoolean(value, attached) }
        fun calls() = value.javaClass.getField("calls").getInt(value)
    }

    private fun instance(child: ByteArray): Node {
        val definitions = mapOf(BASE.replace('/', '.') to baseClass(), RECEIVER.replace('/', '.') to receiverClass(),
            Material3SemanticsGuard.CLASS_NAME to child)
        val loader = object : ClassLoader(javaClass.classLoader) {
            override fun findClass(name: String): Class<*> {
                val bytes = definitions[name] ?: return super.findClass(name)
                return defineClass(name, bytes, 0, bytes.size)
            }
        }
        val type = loader.loadClass(Material3SemanticsGuard.CLASS_NAME)
        return Node(type.getConstructor().newInstance(), loader.loadClass(RECEIVER.replace('/', '.')))
    }

    private fun baseClass() = classBytes(BASE, "java/lang/Object") {
        visitField(ACC_PUBLIC, "attached", "Z", null, null).visitEnd()
        visitMethod(ACC_PUBLIC, "isAttached", "()Z", null, null).apply {
            visitCode(); visitVarInsn(ALOAD, 0); visitFieldInsn(GETFIELD, BASE, "attached", "Z")
            visitInsn(IRETURN); visitMaxs(0, 0); visitEnd()
        }
    }

    private fun receiverClass() = ClassWriter(0).apply {
        visit(V1_8, ACC_PUBLIC or ACC_ABSTRACT or ACC_INTERFACE, RECEIVER, null, "java/lang/Object", null)
        visitEnd()
    }.toByteArray()

    private fun childClass() = classBytes(CHILD, BASE) {
        visitField(ACC_PUBLIC, "calls", "I", null, null).visitEnd()
        visitMethod(ACC_PUBLIC, "applySemantics", "(L$RECEIVER;)V", null, null).apply {
            visitCode()
            val attached = Label()
            visitVarInsn(ALOAD, 0); visitMethodInsn(INVOKEVIRTUAL, BASE, "isAttached", "()Z", false)
            visitJumpInsn(IFNE, attached)
            visitTypeInsn(NEW, "java/lang/IllegalStateException"); visitInsn(DUP)
            visitLdcInsn("visitAncestors called on an unattached node")
            visitMethodInsn(INVOKESPECIAL, "java/lang/IllegalStateException", "<init>", "(Ljava/lang/String;)V", false)
            visitInsn(ATHROW); visitLabel(attached)
            visitVarInsn(ALOAD, 0); visitInsn(DUP); visitFieldInsn(GETFIELD, CHILD, "calls", "I")
            visitInsn(ICONST_1); visitInsn(IADD); visitFieldInsn(PUTFIELD, CHILD, "calls", "I")
            visitInsn(RETURN); visitMaxs(0, 0); visitEnd()
        }
    }

    private fun classBytes(name: String, parent: String, body: ClassWriter.() -> Unit) =
        ClassWriter(ClassWriter.COMPUTE_FRAMES or ClassWriter.COMPUTE_MAXS).apply {
            visit(V1_8, ACC_PUBLIC, name, null, parent, null)
            visitMethod(ACC_PUBLIC, "<init>", "()V", null, null).apply {
                visitCode(); visitVarInsn(ALOAD, 0); visitMethodInsn(INVOKESPECIAL, parent, "<init>", "()V", false)
                visitInsn(RETURN); visitMaxs(0, 0); visitEnd()
            }
            body(); visitEnd()
        }.toByteArray()

    companion object {
        private const val BASE = "androidx/compose/ui/Modifier\$Node"
        private const val RECEIVER = "androidx/compose/ui/semantics/SemanticsPropertyReceiver"
        private val CHILD = Material3SemanticsGuard.CLASS_NAME.replace('.', '/')
    }
}
