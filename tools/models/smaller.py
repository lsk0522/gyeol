"""Stores the weights of a model in 8 bits: smaller.py from.tflite to.tflite [operations...]

With the fast part of LiteRT, depthwise convolutions have to keep their full weights. They are small anyway."""
import copy, sys
from litert_quantizer import Quantizer, recipe
src,dst,*only=sys.argv[1:]
all_of_it=recipe.dynamic_wi8_afp32()
parts=[copy.deepcopy(all_of_it[0])|{'operation':o} for o in only]
Quantizer(src, parts or all_of_it).quantize().export_model(dst)
