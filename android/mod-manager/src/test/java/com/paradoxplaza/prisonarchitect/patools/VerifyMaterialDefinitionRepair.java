package com.paradoxplaza.prisonarchitect.patools;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Runs separately with a small heap, like a memory-constrained mod manager. */
final class VerifyMaterialDefinitionRepair {
    public static void main(String[] arguments) {
        byte[] source = new byte[7 * 1024 * 1024];
        Arrays.fill(source, (byte) '\n');
        if (MaterialDefinitionRepair.repairNestedSprites(source) != null) {
            throw new AssertionError("Blank materials changed");
        }
        byte[] tail = ("BEGIN Object\nName Banner\nBEGIN Sprite\nx 0\ny 1\n"
                + "BEGIN Sprite\nx 0\ny 1\nEND\n").getBytes(StandardCharsets.UTF_8);
        System.arraycopy(tail, 0, source, source.length - tail.length, tail.length);
        byte[] repaired = MaterialDefinitionRepair.repairNestedSprites(source);
        if (repaired == null || repaired.length >= source.length || repaired[0] != '\n') {
            throw new AssertionError("Large materials were not repaired");
        }
        if (MaterialDefinitionRepair.repairNestedSprites(repaired) != null) {
            throw new AssertionError("Repair was not idempotent");
        }
        System.out.println("Large materials repair verified with a 64 MiB heap.");
    }
}
