#!/bin/bash
# Mete las skills Canva, NVIDIA y Modo Negocio con gráficas, la tarjeta KEYS, quita ULTRON CODE y el rescate de la key vieja de Groq, en un APK de ULTRON ya compilado (el que trae TV, Bocinas, Alarmas e Internet, cuyo código no está en este repo).
# Solo cambia: Comandos, MainActivity, Ajustes, AjustesActivity, Cerebro, ChatLocal, Cerebro7B, Panel7B, Rescate, UltronComandos, CerebroAjustes y ManualActivity, Descarga7B, PantallaCerebro y SkillDiseno (llamadas sueltas), el manifest (la pantalla y la versión) y agrega un dex con Canva, KeyVieja, Nvidia, Keys y SinCode.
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
# La key de Groq de las versiones viejas se pasa cifrada antes de que Ajustes la borre
j=glob.glob(u+'/smali*/mx/ultron/voz/Ajustes.smali')[0]
cambia(j,r'(\.method private final quitarElevenLabs\(\)V\n\s*\.locals \d+\n)',lambda m:m[1]+'''
    sget-object v0, Lmx/ultron/voz/KeyVieja;->INSTANCE:Lmx/ultron/voz/KeyVieja;

    invoke-virtual {v0}, Lmx/ultron/voz/KeyVieja;->rescatar()V
''')
# NVIDIA: contesta antes que Groq
N='Lmx/ultron/voz/Nvidia;'
S=lambda reg:'    sget-object %s, %s->INSTANCE:%s\n\n'%(reg,N,N)
b=glob.glob(u+'/smali*/mx/ultron/voz/Cerebro.smali')[0]; X='Landroid/content/Context;'; T='Ljava/lang/String;'
def entrada(f,firma,codigo): cambia(f,r'(\.method [^\n]*'+re.escape(firma)+r'\n\s*\.locals [1-9]\d*\n)',lambda m:m[1]+'\n'+codigo)
def da(regs,llama,si): return S('v0')+'    invoke-virtual {v0, %s}, %s->%s\n\n    %s v0\n\n    if-eqz v0, :nvidia_no\n\n    %s\n\n    :nvidia_no\n'%(regs,N,llama,'move-result' if llama.endswith('Z') else 'move-result-object',si)
entrada(b,' callar()V',S('v0')+'    invoke-virtual {v0}, %s->callar()V\n'%N)
entrada(b,' comando(%s%s)%s'%(X,T,T),da('p1, p2','comando(%s%s)%s'%(X,T,T),'return-object v0'))
entrada(b,' usarGroq(%s)%s'%(X,T),da('p1','enVezDeGroq()'+T,'return-object v0').replace('{v0, p1}','{v0}'))
cambia(b,r'(\.method public final preguntar\(Landroid/content/Context;Ljava/lang/String;\)V\n(?:(?!\.end method).*\n)*?    invoke-virtual \{p0\}, Lmx/ultron/voz/Cerebro;->callar\(\)V\n)',lambda m:m[1]+'\n'+da('p1, p2','atender(%s%s)Z'%(X,T),'return-void'))
def ogroq(f,antes=''): cambia(f,'('+antes+r')    sget-object (\w+), Lmx/ultron/voz/GroqTurbo;->INSTANCE:Lmx/ultron/voz/GroqTurbo;\n\s*invoke-virtual \{\2, (\w+)\}, Lmx/ultron/voz/GroqTurbo;->activo\(Landroid/content/Context;\)Z\n',lambda m:m[1]+S(m[2])+'    invoke-virtual {%s, %s}, %s->oGroq(%s)Z\n'%(m[2],m[3],N,X))
ogroq(b,r'\.method public final cual\([^\n]*\n\s*\.locals \d+\n\s*(?:\.line \d+\n)?'); ogroq(glob.glob(u+'/smali*/mx/ultron/voz/ChatLocal.smali')[0])
cambia(a,r'    const-string (\w+), "TURBO GROQ"\n',lambda m:S(m[1])+'    invoke-virtual {%s}, %s->letrero()%s\n\n    move-result-object %s\n'%(m[1],N,T,m[1]))
entrada(a,' pintarPuntito()V',S('v0')+'    invoke-virtual {v0}, %s->cambioLetrero()Z\n\n    move-result v0\n\n    if-eqz v0, :nvidia_no\n\n    const/4 v0, 0x0\n\n    iput-object v0, p0, Lmx/ultron/voz/MainActivity;->cerebroVisto:Lmx/ultron/voz/Cerebro$Cual;\n\n    :nvidia_no\n'%N)
cambia(glob.glob(u+'/smali*/mx/ultron/voz/AjustesActivity.smali')[0],r'(const-string v3, "tavily"\n(?:(?!\.end method).*\n)*?    invoke-direct/range \{v0 \.\. v8\}, Lmx/ultron/voz/KeyAjustes;-><init>[^\n]*\n)(\s*const p1,)',lambda m:m[1]+'\n'+(S('p1')+'    invoke-virtual {p1, p0}, %s->ajustes(Landroid/app/Activity;)V\n'%N).replace('Nvidia','Jornada')+m[2])
# Todas las keys en una tarjeta, hasta arriba de Ajustes. Va al último: Bocinas y TV también acomodan tarjetas.
cambia(glob.glob(u+'/smali*/mx/ultron/voz/AjustesActivity.smali')[0],r'(    invoke-static/range \{p0 \.\. p0\}, Lmx/ultron/voz/hogar/Dispositivos;->ajustes\(Landroid/app/Activity;\)V\n)',lambda m:m[1]+'\n'+(S('v0')+'    move-object/from16 v1, p0\n\n    invoke-virtual {v0, v1}, %s->ajustes(Landroid/app/Activity;)V\n'%N).replace('Nvidia','Keys'))
# Con la key de NVIDIA no se pide descargar ULTRON CODE, y sin internet se queda en pausa
v=lambda n:glob.glob(u+'/smali*/mx/ultron/voz/'+n+'.smali')[0]
cambia(a,r'(->letrero\(\)Ljava/lang/String;\n\s*move-result-object \w+\n\s*)const-string (\w+), "#2ECC71"\n',lambda m:m[1]+S(m[2]).lstrip()+'    invoke-virtual {%s}, %s->color()%s\n\n    move-result-object %s\n'%(m[2],N,T,m[2]))
entrada(v('Cerebro7B'),' getPRIMERO()'+T,da('p0','enVezDeCode()'+T,'return-object v0').replace('{v0, p0}','{v0}'))
P='Lkotlin/Pair;'
entrada(v('ChatLocal'),' ultimoCodigo(%s)%s'%(X,P),da('p1','ultimoCodigo(%s)%s'%(X,P),'return-object v0'))
entrada(v('ChatLocal'),' comando(%s%s%s)Z'%(X,T,T),(S('v0')+'    move-object/from16 v1, p1\n\n    move-object/from16 v2, p3\n\n    invoke-virtual {v0, v1, v2}, %s->haceArchivo(%s%s)Z\n\n    move-result v0\n\n    if-eqz v0, :nvidia_no\n\n    const/4 v0, 0x0\n\n    return v0\n\n    :nvidia_no\n'%(N,X,T)))
def estatico(f,texto,metodo): cambia(v(f),r'    const-string (\w+), "'+re.escape(texto)+r'[^"]*"\n',lambda m:m[0]+'\n    invoke-static {%s}, %s->%s(%s)%s\n\n    move-result-object %s\n'%(m[1],N,metodo,T,T,m[1]))
estatico('UltronComandos','Para responder eso se necesita el cerebro local.','sinDescargar'); estatico('Cerebro','Falta el cerebro local: desc','sinDescargar'); estatico('ManualActivity','Al terminar este manual se descarga','manual')
cambia(v('ManualActivity'),r'(    const-string \w+, "En la pantalla principal est[^\n]*\n(?:(?!\.end method).*\n)*?    invoke-virtual \{\w+\}, Ljava/lang/StringBuilder;->toString\(\)Ljava/lang/String;\n\s*move-result-object (\w+)\n)',lambda m:m[1]+'\n    invoke-static {%s}, %s->manual(%s)%s\n\n    move-result-object %s\n'%(m[2],N,T,T,m[2]))
cambia(v('Panel7B'),r'(    iget-object (\w+), p0, Lmx/ultron/voz/Panel7B;->boton:Landroid/widget/Button;\n(?:(?!\.end method|    iget-object).*\n)*?)    invoke-virtual \{\2, (\w+)\}, Landroid/widget/Button;->setVisibility\(I\)V\n',lambda m:m[1]+'    invoke-static {%s, %s}, %s->verDescarga(Landroid/view/View;I)V\n'%(m[2],m[3],N))
cambia(v('CerebroAjustes'),r'    invoke-virtual \{\w+\}, Lmx/ultron/voz/ModeloCerebro\$Companion;->sePuede\(\)Z\n(?=(?:(?!\.end method|sePuede).*\n)*?    const-string \w+, "VER DESCARGA")',lambda m:'    invoke-static {}, %s->ofreceDescarga()Z\n'%N)
# Sin ULTRON CODE: no se ve, no se descarga y no contesta
F='    sget-boolean v0, Lmx/ultron/voz/SinCode;->fuera:Z\n\n    if-eqz v0, :con_code\n\n    %s\n\n    :con_code\n'
D='Lmx/ultron/voz/Descarga7B$Paso;'
entrada(v('Cerebro7B'),' activo(%s)Lmx/ultron/voz/Qwen;'%X,F%'const/4 v0, 0x0\n\n    return-object v0')
entrada(v('Descarga7B'),' paso(%s)%s'%(X,D),F%('sget-object v0, %s->NADA:%s\n\n    return-object v0'%(D,D)))
entrada(v('Descarga7B'),' empezar(%sLmx/ultron/voz/Qwen;)%s'%(X,T),'    invoke-static {}, Lmx/ultron/voz/SinCode;->noBaja()%s\n\n    move-result-object v0\n\n    if-eqz v0, :con_code\n\n    return-object v0\n\n    :con_code\n'%T)
entrada(v('PantallaCerebro'),' qwen()V',F%'return-void')
entrada(v('ChatLocal'),' comando(%s%s%s)Z'%(X,T,T),'    move-object/from16 v0, p1\n\n    move-object/from16 v1, p2\n\n    move-object/from16 v2, p3\n\n    invoke-static {v0, v1, v2}, Lmx/ultron/voz/SinCode;->comando(%s%s%s)Z\n\n    move-result v0\n\n    if-eqz v0, :con_code\n\n    const/4 v0, 0x1\n\n    return v0\n\n    :con_code\n'%(X,T,T))
def letra(f,viejo,nuevo):
    e=lambda t:''.join(c if ord(c)<128 else '\\u%04x'%ord(c) for c in t); s=open(v(f),encoding='utf8').read(); assert s.count(e(viejo)),(f,viejo); open(v(f),'w',encoding='utf8').write(s.replace(e(viejo),e(nuevo)))
letra('ManualActivity','luego a internet con Tavily y al final a ULTRON CODE','y luego a internet con Tavily'); letra('ManualActivity','Oye ULTRON, usa ULTRON CODE','Oye ULTRON, crea un archivo juego.py'); letra('ManualActivity','abre el chat sin internet, bueno para código (hay que descargarlo antes)','escribe el código; luego di guárdalo como juego.py')
letra('ManualActivity','Oye ULTRON, modo gama baja','Oye ULTRON, prueba mis keys'); letra('ManualActivity','revisa la RAM del celular y descarga el cerebro ligero','dice cuáles funcionan')
letra('PantallaCerebro','O el cerebro local, para conversar','El cerebro local, para conversar'); letra('Comandos','(meta ai|meta|ai|ia|bot','(ai|ia|bot')
for x in ('Cerebro','SkillDiseno'): letra(x,'en Ajustes, en Cerebro Turbo Groq.','en Ajustes, en Keys.')
# Modo Negocio: se cambia completo por el de este repo (era idéntico al del APK 6.8)
import os
for x in glob.glob(u+'/smali*/mx/ultron/voz/Negocio*.smali'): os.remove(x)
# Links clicables y cambio de cerebro en silencio: estos también eran idénticos, entran completos
for n in 'Rescate Tavily UltronBrainLocal GroqTurbo Voz Historial'.split():
    l=glob.glob(u+'/smali*/mx/ultron/voz/'+n+'.smali')+glob.glob(u+'/smali*/mx/ultron/voz/'+n+'$*.smali')
    if not l: raise SystemExit('Falta '+n)
    for x in l: os.remove(x)
entrada(b,' sinTurbo(%s%sZ)V'%(X,T),'    sget-object v0, Lmx/ultron/voz/Rescate;->INSTANCE:Lmx/ultron/voz/Rescate;\n\n    invoke-virtual {v0, p1, p2, p3}, Lmx/ultron/voz/Rescate;->sinGroq(%s%sZ)V\n\n    return-void\n'%(X,T))
for n in ('MainActivity','ChatLocalActivity'): cambia(v(n),r'(\.method private final burbuja\((?:(?!\.end method).*\n)*?    invoke-virtual \{(\w+), \w+\}, Landroid/widget/TextView;->setTextIsSelectable\(Z\)V\n)',lambda m:m[1]+'\n    invoke-static {%s}, Lmx/ultron/voz/Enlaces;->poner(Landroid/widget/TextView;)V\n'%m[2])
m=u+'/AndroidManifest.xml'
cambia(m,r'(<activity [^>]*android:name="\.NegocioActivity"[^>]*/>)',lambda x:x[1]+'\n        '+x[1].replace('.NegocioActivity','.CanvaActivity').replace('Modo Negocio','Canva y diseños'))
y=u+'/apktool.yml'; s=open(y).read(); s=re.sub(r'versionCode: \S+','versionCode: 45',s); s=re.sub(r'versionName: \S+','versionName: 6.9.3',s); open(y,'w').write(s)
P
java -jar "$APKTOOL" b -q -o "$W/b.apk" "$W/u"
mkdir "$W/d" "$W/x"
java -cp "$LIBS/r8.jar" com.android.tools.r8.D8 --release --min-api 26 --lib "$FW" --classpath "$AQUI/build/obj" --classpath "$KOTLINC/lib/kotlin-stdlib.jar" --output "$W/d" "$AQUI"/build/obj/mx/ultron/voz/Canva*.class "$AQUI"/build/obj/mx/ultron/voz/KeyVieja*.class "$AQUI"/build/obj/mx/ultron/voz/Nvidia*.class "$AQUI"/build/obj/mx/ultron/voz/{Keys,SinCode}{,\$*}.class "$AQUI"/build/obj/mx/ultron/voz/{Negocio,Jornada,GraficaView}*.class "$AQUI"/build/obj/mx/ultron/voz/{Enlaces,Rescate,Tavily,UltronBrainLocal,GroqTurbo,Voz,Historial}{,\$*}.class
unzip -q "$W/b.apk" AndroidManifest.xml classes.dex -d "$W/x"
cp "$W/d/classes.dex" "$W/x/classes3.dex"
unzip -l "$BASE" | grep -q classes3.dex && { echo "El APK ya trae classes3.dex"; exit 1; }
# Todo lo demás se queda byte por byte como venía
cp "$BASE" "$W/n.apk"; (cd "$W/x" && zip -q "$W/n.apk" AndroidManifest.xml classes.dex classes3.dex)
zipalign -f -p 4 "$W/n.apk" "$W/z.apk"
apksigner sign --ks "$KS" --ks-pass pass:${CLAVE:-ultron123} --out "$SALE" "$W/z.apk"; rm -f "$SALE.idsig"
apksigner verify "$SALE" && echo "APK listo: $SALE"
