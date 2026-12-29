#!/usr/bin/env bb
(require '[babashka.fs :as fs]
         '[babashka.process :as proc]
         '[clojure.string :as str])

(def here (fs/parent (fs/canonicalize *file*)))
(def template (slurp (str (fs/path here "threaded-gc.clj.in"))))
(def blood (or (System/getenv "BLOOD_JOLT")
               (str (fs/path (fs/parent (fs/parent here)) "target/blood-jolt/jolt"))))
(def modes [["Chez" (or (System/getenv "CHEZ_JOLT") "jolt") "request"]
            ["Blood" blood "request"]
            ["Blood arena" blood "jolt.arena/call-with-arena request"]])

(defn measure [[_ binary call] forced? rps?]
  (let [requests (if rps? 8192 1024)
        total (* 4 requests)
        checksum (+ (* requests 127) (reduce + (range requests)) 4095)
        script (fs/create-temp-file {:suffix ".clj"})]
    (try
      (spit (str script) (-> template
                             (str/replace "RUN-REQUEST" call)
                             (str/replace "FORCE-GC" (str forced?))
                             (str/replace "REQUEST-COUNT" (str requests))
                             (str/replace "THROUGHPUT-ONLY" (str rps?))
                             (str/replace "FINAL-GC" (if rps? "nil" "(System/gc)"))))
      (let [child (proc/process {:out :string :err :string} binary (str script))
            result (deref child 120000 nil)]
        (when-not result
          (proc/destroy-tree child)
          (throw (ex-info "Benchmark timed out" {:binary binary})))
        (when-not (zero? (:exit result))
          (throw (ex-info (:err result) {:binary binary :exit (:exit result)})))
        (let [rows (group-by first (map #(str/split % #"\s+") (str/split-lines (:out result))))
              times (sort (map #(parse-long (second %)) (rows "NS")))
              wall (some-> (rows "WALL") first second parse-long)]
          (when-not (and (= (rows "WORKER") (repeat 4 ["WORKER" (str checksum) (str requests)]))
                         (= (count times) (if rps? 0 total))
                         (= 1 (count (rows "WALL"))) (pos? (or wall 0)))
            (throw (ex-info "Incomplete workload or checksum mismatch" {:workers (rows "WORKER")})))
          (cond-> {:rate (/ (* total 1e9) wall)}
            (not rps?) (assoc :p99 (/ (nth times (dec (long (Math/ceil (* 0.99 total))))) 1e6)))))
      (finally (fs/delete-if-exists script)))))

(defn report [[[label] forced?] {:keys [rate p99]}]
  (println (str label (when p99 (str " periodic GC=" forced?))
                (format "  %.0f req/s" rate) (when p99 (format "  p99 %.3f ms" p99)))))

(defn median [xs] (nth (sort xs) (quot (count xs) 2)))

(when-not (contains? #{[] ["--rps"]} (vec *command-line-args*))
  (println "Usage: bb bench/blood-jolt-expr/threaded-gc.bb [--rps]")
  (System/exit (if (= ["--help"] (vec *command-line-args*)) 0 2)))

(let [rps? (= ["--rps"] (vec *command-line-args*))
      configs (for [forced? (if rps? [false] [false true]) mode modes] [mode forced?])
      rng (java.util.Random. 731)
      samples (for [round (range 1 6)
                    :let [order (java.util.ArrayList. configs)
                          _ (java.util.Collections/shuffle order rng)]
                    [mode forced? :as config] order]
                (let [sample (measure mode forced? rps?)]
                  (print "round" round "")
                  (report config sample)
                  [config sample]))
      by-config (group-by first samples)]
  (println "Medians across five fresh processes")
  (doseq [config configs]
    (let [results (map second (by-config config))]
      (report config (cond-> {:rate (median (map :rate results))}
                       (not rps?) (assoc :p99 (median (map :p99 results))))))))
