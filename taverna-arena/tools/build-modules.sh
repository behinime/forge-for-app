set -e
R=/home/user/forge-for-app; W=/home/user/a216
FULL=$(cat /tmp/claude-0/cpfull.txt); O=$(echo $FULL | tr ':' '\n' | grep -v "forge-\(core\|game\|ai\|gui\)-2" | paste -sd:)
CP=$O
for m in core game ai gui; do rm -rf $W/$m; mkdir -p $W/$m
 J=$(echo $FULL | tr ':' '\n' | grep "forge-$m-2"); (cd $W/$m && unzip -qo $J -x '*.class')
 find $R/forge-$m/src/main/java -name '*.java' > $W/$m.lst
 javac -nowarn --release 17 -encoding UTF-8 -proc:none -cp "$CP" -d $W/$m @$W/$m.lst 2>&1 | grep -v "^Note\|Picked\|warning" || true
 CP=$W/$m:$CP; echo $m $(find $W/$m -name '*.class' | wc -l) old $(unzip -l $J | grep -c class$); done
echo "$CP" > $W/cp.txt
rm -rf $W/app; mkdir $W/app
javac -nowarn --release 17 -cp "/home/user/arena/tools/android-all.jar:$CP" -d $W/app $R/taverna-arena/engine/src/it/simone/forgearena/*.java $R/taverna-arena/android/src/it/simone/arena/MainActivity.java
echo app ok
