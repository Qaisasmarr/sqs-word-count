#!/bin/sh
set -eu
mkdir -p out
java -m jdk.compiler/com.sun.tools.javac.Main -d out \
    src/main/java/jobs/JobApi.java src/main/java/jobs/WordCount.java \
    src/test/java/jobs/ApiChecks.java src/test/java/jobs/WordCountChecks.java \
    src/test/java/jobs/ConcurrentJobChecks.java
java -ea -cp out jobs.WordCountChecks
java -ea -cp out jobs.ApiChecks
java -ea -cp out jobs.ConcurrentJobChecks
