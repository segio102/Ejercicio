#!/bin/bash
# Mete la skill Canva en un APK de ULTRON ya compilado (el que trae TV, Bocinas, Alarmas e Internet, cuyo código no está en este repo).
# Solo cambia: Comandos (1 llamada), MainActivity (1 llamada), el manifest (la pantalla y la versión) y agrega un dex con Canva.
# Uso: canva.sh BASE.apk SALIDA.apk   (primero corre build-local.sh: de ahí salen las clases de Canva)
set -e
BASE=$(realpath "$1"); SALE=$(realpath -m "$2"); AQUI=$(cd "$(dirname "$0")/.." && pwd)
: ${APKTOOL:?ruta a apktool.jar} ${FW:?ruta a android-all.jar} ${LIBS:?carpeta de build-local.sh} ${KS:?llave para firmar} ${KOTLINC:?ruta a kotlinc/}
W=$(mktemp -d); trap 'rm -rf "$W"' EXIT
java -jar "$APKTOOL" d -f -q -o "$W/u" "$BASE"
python3 -I - "$W/u" <<'P'
import sys,re,glob
u=sys.argv[1]
def cambia(f,viejo,nuevo):
    s=open(f,encoding='utf8').read(); assert len(re.findall(viejo,s))==1,(f,viejo); open(f,'w',encoding='utf8').write(re.sub(viejo,lambda m:nuevo(m),s))
c=glob.glob(u+'/smali*/mx/ultron/voz/Comandos.smali')[0]; a=glob.glob(u+'/smali*/mx/ultron/voz/MainActivity.smali')[0]
assert 'voz/Canva;' not in open(c).read(),'ya trae Canva'
# Después de TV, Bocinas, Alarmas e Internet; antes de Negocio
cambia(c,r'(hogar/Dispositivos;->comando\([^\n]*\n\s*move-result v4\n\s*if-eqz v4, (:cond_\w+)\n\s*const/4 v4, 0x1\n\s*return v4\n(?:\s*\.line \d+\n)?\s*\2\n)',lambda m:m[1]+'''
    sget-object v4, Lmx/ultron/voz/Canva;->INSTANCE:Lmx/ultron/voz/Canva;

    invoke-virtual {v4, v1, v2, v3}, Lmx/ultron/voz/Canva;->comando(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;)Z

    move-result v4

    if-eqz v4, :canva_no

    const/4 v4, 0x1

    return v4

    :canva_no
''')
cambia(a,r'(    invoke-static/range \{p0 \.\. p0\}, Lmx/ultron/voz/hogar/Dispositivos;->principal\(Landroid/app/Activity;\)V\n)',lambda m:'''    sget-object p1, Lmx/ultron/voz/Canva;->INSTANCE:Lmx/ultron/voz/Canva;

    move-object/from16 v0, p0

    check-cast v0, Landroid/app/Activity;

    invoke-virtual {p1, v0}, Lmx/ultron/voz/Canva;->principal(Landroid/app/Activity;)V

'''+m[1])
m=u+'/AndroidManifest.xml'
cambia(m,r'(<activity [^>]*android:name="\.NegocioActivity"[^>]*/>)',lambda x:x[1]+'\n        '+x[1].replace('.NegocioActivity','.CanvaActivity').replace('Modo Negocio','Canva y diseños'))
y=u+'/apktool.yml'; s=open(y).read(); s=re.sub(r'versionCode: \S+','versionCode: 41',s); s=re.sub(r'versionName: \S+','versionName: 6.9',s); open(y,'w').write(s)
P
java -jar "$APKTOOL" b -q -o "$W/b.apk" "$W/u"
mkdir "$W/d" "$W/x"
java -cp "$LIBS/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$FW" --classpath "$AQUI/build/obj" --classpath "$KOTLINC/lib/kotlin-stdlib.jar" --output "$W/d" "$AQUI"/build/obj/mx/ultron/voz/Canva*.class
unzip -q "$W/b.apk" AndroidManifest.xml classes.dex -d "$W/x"
cp "$W/d/classes.dex" "$W/x/classes3.dex"
unzip -l "$BASE" | grep -q classes3.dex && { echo "El APK ya trae classes3.dex"; exit 1; }
# Todo lo demás se queda byte por byte como venía
cp "$BASE" "$W/n.apk"; (cd "$W/x" && zip -q "$W/n.apk" AndroidManifest.xml classes.dex classes3.dex)
zipalign -f -p 4 "$W/n.apk" "$W/z.apk"
apksigner sign --ks "$KS" --ks-pass pass:${CLAVE:-ultron123} --out "$SALE" "$W/z.apk"; rm -f "$SALE.idsig"
apksigner verify "$SALE" && echo "APK listo: $SALE"
