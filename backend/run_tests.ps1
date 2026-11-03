$base = "D:\Github\Digital-Evidence-Graph\backend"
$m2 = "C:\Users\Lenovo\.m2\repository"
$jars = (Get-ChildItem -Path $m2 -Filter "*.jar" -Recurse | Select-Object -ExpandProperty FullName) -join ";"
$cp = "$base\target\classes;$base\target\test-classes;$jars"
& "C:\Program Files\Java\jdk-21.0.12.1\bin\java.exe" -cp $cp com.digital.evidencegraph.TestRunner
