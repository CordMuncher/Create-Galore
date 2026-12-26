cd /root/lab/live && javac --release 21 -nowarn -proc:none -cp "$(cat /root/lab/cp.txt)/root/lab/mod/cglab.jar" -d . *.java 2>&1 | grep -v "Picked up\|^Note"
true
