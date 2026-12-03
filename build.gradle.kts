plugins { id("pa.game-build") }

dependencies {
    add("gameSmali", libs.smali.assembler)
    add("gameSmali", libs.smali.disassembler)
}
