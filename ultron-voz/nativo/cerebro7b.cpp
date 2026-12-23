// CEREBRO LOCAL (skill cerebro-local-ultron): llama.cpp dentro de ULTRON. Aquí no se abre ninguna conexión.
// Lo usa Llama.kt. Un cerebro a la vez y todo desde un solo hilo, menos parar().
#include "llama.h"
#include <jni.h>
#include <algorithm>
#include <atomic>
#include <string>
#include <vector>
#ifdef __ANDROID__
#include <android/log.h>
#endif

namespace {
struct Cerebro {
    llama_model * modelo = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    std::vector<llama_token> ya;          // lo que ya leyó: si la plática sigue igual, no lo vuelve a leer
    std::atomic<bool> parar{false};
};

void bitacora(ggml_log_level nivel, const char * t, void *) {
    if (nivel < GGML_LOG_LEVEL_WARN || nivel == GGML_LOG_LEVEL_CONT) return;
#ifdef __ANDROID__
    __android_log_write(nivel == GGML_LOG_LEVEL_ERROR ? ANDROID_LOG_ERROR : ANDROID_LOG_WARN, "ULTRON7B", t);
#else
    fputs(t, stderr);
#endif
}

std::vector<llama_token> partir(const Cerebro & c, const std::string & t) {
    int n = -llama_tokenize(c.vocab, t.data(), (int) t.size(), nullptr, 0, false, true);
    std::vector<llama_token> r(std::max(n, 0));
    if (n > 0) llama_tokenize(c.vocab, t.data(), (int) t.size(), r.data(), n, false, true);
    return r;
}

std::string texto(JNIEnv * e, jbyteArray a) {
    std::string s(e->GetArrayLength(a), '\0');
    e->GetByteArrayRegion(a, 0, (jsize) s.size(), (jbyte *) &s[0]);
    return s;
}

/// Si lo paraste a medias, deja apuntado solo lo que de verdad quedó leído
void emparejar(Cerebro & c) {
    auto mem = llama_get_memory(c.ctx);
    size_t hay = (size_t) (llama_memory_seq_pos_max(mem, 0) + 1);
    if (hay < c.ya.size()) c.ya.resize(hay);
    llama_memory_seq_rm(mem, 0, (llama_pos) c.ya.size(), -1);
}
}

extern "C" {

JNIEXPORT jlong JNICALL Java_mx_ultron_voz_Llama_cargar(JNIEnv * e, jobject, jstring ruta, jint contexto, jint hilos) {
    llama_log_set(bitacora, nullptr);
    llama_backend_init();
    auto mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = LLAMA_LOAD_MODE_MMAP;  // el archivo se lee directo: Android puede soltar esa memoria si la ocupa
    mp.use_extra_bufts = false;           // sin esto haría otra copia de 4.7 GB en la RAM
    const char * r = e->GetStringUTFChars(ruta, nullptr);
    auto c = new Cerebro();
    c->modelo = llama_model_load_from_file(r, mp);
    e->ReleaseStringUTFChars(ruta, r);
    if (!c->modelo) { delete c; return 0; }
    c->vocab = llama_model_get_vocab(c->modelo);
    auto cp = llama_context_default_params();
    cp.n_ctx = contexto; cp.n_batch = 64; cp.n_ubatch = 64; cp.n_seq_max = 1;
    cp.n_threads = hilos; cp.n_threads_batch = hilos;
    cp.abort_callback = [](void * p) { return ((Cerebro *) p)->parar.load(); };
    cp.abort_callback_data = c;
    c->ctx = llama_init_from_model(c->modelo, cp);
    if (!c->ctx) { llama_model_free(c->modelo); delete c; return 0; }
    return (jlong) c;
}

JNIEXPORT jint JNICALL Java_mx_ultron_voz_Llama_cuenta(JNIEnv * e, jobject, jlong h, jbyteArray t) {
    return (jint) partir(*(Cerebro *) h, texto(e, t)).size();
}

/// 0 = acabó, 1 = se le acabó el espacio, 2 = lo paraste, -1 = no cabe, -2 = falló
JNIEXPORT jint JNICALL Java_mx_ultron_voz_Llama_pensar(JNIEnv * e, jobject, jlong h, jbyteArray t, jint maximo, jfloat temp, jobject oye) {
    auto & c = *(Cerebro *) h;
    c.parar = false;
    auto clase = e->GetObjectClass(oye);
    auto leyendo = e->GetMethodID(clase, "leyendo", "(II)V");
    auto trozo = e->GetMethodID(clase, "trozo", "([B)V");
    auto todo = partir(c, texto(e, t));
    const int n = (int) todo.size(), espacio = (int) llama_n_ctx(c.ctx);
    if (n == 0 || n + 16 > espacio) return -1;

    // Lo que se repite de la plática ya está leído
    size_t igual = 0;
    while (igual < c.ya.size() && igual < todo.size() - 1 && c.ya[igual] == todo[igual]) igual++;
    c.ya.resize(igual);
    llama_memory_seq_rm(llama_get_memory(c.ctx), 0, (llama_pos) igual, -1);

    const int falta = n - (int) igual;
    for (int i = (int) igual; i < n; ) {
        const int k = std::min(64, n - i);
        const int r = llama_decode(c.ctx, llama_batch_get_one(todo.data() + i, k));
        if (r != 0) { emparejar(c); return r == 2 || c.parar ? 2 : -2; }
        c.ya.insert(c.ya.end(), todo.begin() + i, todo.begin() + i + k);
        i += k;
        e->CallVoidMethod(oye, leyendo, i - (int) igual, falta);
        if (e->ExceptionCheck()) return -2;
    }

    auto s = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(s, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(s, llama_sampler_init_penalties(llama_vocab_n_tokens(c.vocab), 64, 1.05f, 0, 0));
    llama_sampler_chain_add(s, llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(s, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(s, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    int como = 1;
    for (int k = 0; k < maximo && (int) c.ya.size() < espacio; k++) {
        if (c.parar) { como = 2; break; }
        llama_token x = llama_sampler_sample(s, c.ctx, -1);
        if (llama_vocab_is_eog(c.vocab, x)) { como = 0; break; }
        char b[256];
        const int l = llama_token_to_piece(c.vocab, x, b, sizeof b, 0, false);
        if (l > 0) {
            auto a = e->NewByteArray(l);
            e->SetByteArrayRegion(a, 0, l, (const jbyte *) b);
            e->CallVoidMethod(oye, trozo, a);
            e->DeleteLocalRef(a);
            if (e->ExceptionCheck()) { como = -2; break; }
        }
        const int r = llama_decode(c.ctx, llama_batch_get_one(&x, 1));
        if (r != 0) { emparejar(c); como = r == 2 || c.parar ? 2 : -2; break; }
        c.ya.push_back(x);
    }
    llama_sampler_free(s);
    return como;
}

/// Desde cualquier hilo
JNIEXPORT void JNICALL Java_mx_ultron_voz_Llama_parar(JNIEnv *, jobject, jlong h) { ((Cerebro *) h)->parar = true; }

JNIEXPORT void JNICALL Java_mx_ultron_voz_Llama_cerrar(JNIEnv *, jobject, jlong h) {
    auto c = (Cerebro *) h;
    llama_free(c->ctx);
    llama_model_free(c->modelo);
    delete c;
}

}
