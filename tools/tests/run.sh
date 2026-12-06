#!/bin/bash
# 纯 Java 算法测试：对话块合并、排版、区域定框
set -e
cd "$(dirname "$0")"
SRC=../../str/src/com/serenova/mirrorlingo
rm -rf out && mkdir out
javac -d out "$SRC/Blocks.java" "$SRC/TextFit.java" "$SRC/RegionFinder.java" \
  BlockTest.java BlockTest2.java FuseTest.java ContinuationTest.java FontGapTest.java \
  HeightListTest.java TextFitTest.java WrapTest.java TruncTest.java RegionTest.java
for t in BlockTest BlockTest2 FuseTest ContinuationTest FontGapTest HeightListTest TextFitTest WrapTest TruncTest RegionTest; do
  echo "=== $t ==="
  java -cp out "$t"
done
