# run.bat – Windows start script

## Logic
```
cd to the folder of this script
mvn -q -DskipTests package        (stop if the build fails)
java -ea -jar target\nexus.jar %*  (pass any options through, e.g. --port 9090)
```
`-ea` is always set so the rep-invariant assertions are active during demos.
