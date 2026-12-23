"""Stores the weights of a model in 8 bits: smaller.py from.tflite to.tflite"""
import sys
from litert_quantizer import Quantizer, recipe
src,dst=sys.argv[1:3]
q=Quantizer(src, recipe.dynamic_wi8_afp32()); res=q.quantize(); res.export_model(dst,overwrite=True) if 'overwrite' in res.export_model.__code__.co_varnames else res.export_model(dst)
