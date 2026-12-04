package pa.android

import org.objectweb.asm.ClassVisitor
import org.objectweb.asm.Label
import org.objectweb.asm.MethodVisitor
import org.objectweb.asm.Opcodes

/** Material 3 1.5.0 can receive a pending semantics callback after its modifier node detaches. */
object Material3SemanticsGuard {
    const val CLASS_NAME = "androidx.compose.material3.internal.ChildSemanticsNode"
    private const val METHOD_DESCRIPTOR = "(Landroidx/compose/ui/semantics/SemanticsPropertyReceiver;)V"

    fun visitor(next: ClassVisitor): ClassVisitor = object : ClassVisitor(Opcodes.ASM9, next) {
        private var guarded = false

        override fun visitMethod(access: Int, name: String, descriptor: String, signature: String?, exceptions: Array<out String>?): MethodVisitor? {
            val method = super.visitMethod(access, name, descriptor, signature, exceptions) ?: return null
            if (name != "applySemantics" || descriptor != METHOD_DESCRIPTOR) return method
            return object : MethodVisitor(Opcodes.ASM9, method) {
                override fun visitCode() {
                    super.visitCode()
                    guarded = true
                    val attached = Label()
                    visitVarInsn(Opcodes.ALOAD, 0)
                    visitMethodInsn(Opcodes.INVOKEVIRTUAL, "androidx/compose/ui/Modifier\$Node", "isAttached", "()Z", false)
                    visitJumpInsn(Opcodes.IFNE, attached)
                    visitInsn(Opcodes.RETURN)
                    visitLabel(attached)
                }
            }
        }

        override fun visitEnd() {
            check(guarded) { "Material 3 ChildSemanticsNode signature changed; review the attachment guard" }
            super.visitEnd()
        }
    }
}
