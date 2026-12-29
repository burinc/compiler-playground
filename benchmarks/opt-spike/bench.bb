(ns opt-spike.bench
  (:require [babashka.process :as p]
            [clojure.java.io :as io]
            [clojure.string :as str]))

(def root (System/getProperty "user.dir"))
(def blood (or (System/getenv "BLOOD_JOLT") (str root "/target/blood-jolt/jolt")))
(def chez (or (System/getenv "CHEZ_JOLT") "jolt"))
(def spike-dir (str root "/benchmarks/opt-spike"))
(def out-dir (str root "/target/opt-spike"))

(defn run-cmd [cmd & {:keys [env dir]}]
  (let [res (apply p/shell {:out :string :err :string :continue true
                            :dir (or dir spike-dir)
                            :extra-env env}
                   cmd)]
    (when (not= 0 (:exit res))
      (binding [*out* *err*]
        (println "COMMAND FAILED:" (pr-str cmd) "exit=" (:exit res))
        (println "STDOUT:" (:out res))
        (println "STDERR:" (:err res))))
    res))

(defn parse-rows [out]
  (into {}
        (for [line (str/split-lines out)
              :when (str/starts-with? line "OPTBENCH|")]
          (let [[_ label med best check] (str/split line #"\|")]
            [label {:med-ms (/ (Double/parseDouble med) 1e6)
                    :best-ms (/ (Double/parseDouble best) 1e6)
                    :check check}]))))

(defn fmt-ms [x]
  (if x (format "%.3f" (double x)) "n/a"))

(defn -main []
  (.mkdirs (io/file out-dir))
  ;; Ensure deps.edn exists in spike-dir
  (spit (str spike-dir "/deps.edn") "{:paths [\".\"]}\n")

  ;; Build scalar C reference
  (let [c-bin (str out-dir "/ref-c")]
    (run-cmd ["clang" "-O2" "-fno-fast-math" (str spike-dir "/ref.c") "-lm" "-o" c-bin])

    ;; Build Chez binaries
    (let [chez-rel (str out-dir "/kernels-chez")
          chez-opt (str out-dir "/kernels-chez-opt-cw")
          _ (println "Building Chez release & --opt --closed-world...")
          t0 (System/nanoTime)
          _ (run-cmd [chez "build" "-m" "kernels" "-o" chez-rel] :env {"JOLT_AOT_CACHE" "1"})
          chez-rel-build-ms (/ (- (System/nanoTime) t0) 1e6)
          t1 (System/nanoTime)
          _ (run-cmd [chez "build" "--opt" "--closed-world" "-m" "kernels" "-o" chez-opt] :env {"JOLT_AOT_CACHE" "1"})
          chez-opt-build-ms (/ (- (System/nanoTime) t1) 1e6)
          modes [["blood-interp" [blood "run" "-m" "kernels"] {"JOLT_NO_JIT" "1"}]
                 ["blood-run"    [blood "run" "-m" "kernels"] {}]
                 ["blood-comp"   [blood "compile" "--stats" "--require-native" "-m" "kernels"] {}]
                 ["chez-run"     [chez "run" "-m" "kernels"] {"JOLT_AOT_CACHE" "1"}]
                 ["chez-build"   [chez-rel] {}]
                 ["chez-opt-cw"  [chez-opt] {}]
                 ["c-O2"         [c-bin] {}]]
          results (into {}
                        (for [[name cmd env] modes]
                          (let [t0 (System/nanoTime)
                                res (run-cmd cmd :env env)
                                wall-ms (/ (- (System/nanoTime) t0) 1e6)]
                            (println (format "  %-13s exit=%d wall=%.1fms" name (:exit res) wall-ms))
                            (when (and (= name "blood-comp") (not (str/blank? (:err res))))
                              (println "   " (str/trim (:err res))))
                            [name {:rows (parse-rows (:out res)) :err (:err res) :exit (:exit res)}])))]
      (println)
      (println (format "Chez build times: release=%.0fms  --opt --closed-world=%.0fms" chez-rel-build-ms chez-opt-build-ms))
      (println)
      (println "| Workload | C -O2 | Blood interp | Blood run | Blood compile | Chez run | Chez build | Chez opt+cw | compile vs run | compile vs opt+cw | checksum |")
      (println "| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- |")
      (let [labels ["sum-squares 500k"
                    "fib 32"
                    "tak 24 16 8"
                    "protocol dispatch 500k"
                    "record field 500k"
                    "double-array gamma 64k"
                    "float-array rgb-pow 32k"]]
        (doseq [lbl labels]
          (let [g (fn [m] (get-in results [m :rows lbl :med-ms]))
                chk (fn [m] (get-in results [m :rows lbl :check]))
                bc (g "blood-comp")
                br (g "blood-run")
                co (g "chez-opt-cw")
                c-vs-r (if (and bc br (> bc 0)) (format "%.2fx" (/ br bc)) "n/a")
                c-vs-o (if (and bc co (> bc 0)) (format "%.2fx" (/ co bc)) "n/a")
                ck (or (chk "blood-comp") (chk "chez-opt-cw") (chk "blood-run"))]
            (println (format "| %s | %s | %s | %s | %s | %s | %s | %s | %s faster | %s | `%s` |"
                             lbl (fmt-ms (g "c-O2")) (fmt-ms (g "blood-interp"))
                             (fmt-ms br) (fmt-ms bc) (fmt-ms (g "chez-run"))
                             (fmt-ms (g "chez-build")) (fmt-ms co) c-vs-r c-vs-o ck))))))))

(-main)
