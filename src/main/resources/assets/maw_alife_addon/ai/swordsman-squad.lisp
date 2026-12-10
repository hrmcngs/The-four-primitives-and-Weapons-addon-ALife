;; Sound strength drops with distance and physical cover.
(defun sound-score (distance-squared radius strength occluded urgent)
  (* strength (max 0 (- 1 (/ (sqrt distance-squared) radius)))
     (if occluded (if urgent 0.68 0.38) 1)))

(defun sound-priority (score previous age same-source urgent previous-urgent fixed-search)
  (let* ((remembered (* previous (max 0 (- 1 (/ age 100))))))
    (and (>= score (if urgent 0.11 0.15))
         (or (not fixed-search) (and urgent (> score 0.65)))
         (or (not same-source) (and urgent (not previous-urgent)) (> age 70))
         (or (> score (+ remembered 0.12))
             (and urgent (not previous-urgent))
             (> age 100)))))

(defun squad-parameters ()
  ;; Nearby contact range, refresh interval, report lifetime, flank lifetime.
  (values 18 16 95 36))

(defun squad-side (rank)
  (cond ((= rank 1) 1) ((= rank 2) -1) (t 0)))

(defun squad-flank (action self-x self-z anchor-x anchor-z side distance)
  (let* ((self-length (max 0.001 (sqrt (+ (* self-x self-x) (* self-z self-z)))))
         (anchor-length (max 0.001 (sqrt (+ (* anchor-x anchor-x) (* anchor-z anchor-z)))))
         (ax (/ anchor-x anchor-length))
         (az (/ anchor-z anchor-length))
         (bearing (/ (+ (* self-x ax) (* self-z az)) self-length))
         (radius (min 4.35 (max 2.8 (* distance 0.68))))
         (turn (if (> bearing 0.4) 0.24 -0.34))
         (should-flank (and (> (abs side) 0) (>= self-length 1.2) (>= anchor-length 0.75)
                            (<= distance 14) (> bearing -0.12)
                            (or (eq action :approach) (eq action :zigzag) (eq action :strike)
                                (eq action :hold) (eq action :dash)))))
    (values should-flank
            (* radius (- (* ax turn) (* az side 0.97)))
            (* radius (+ (* az turn) (* ax side 0.97)))
            1.24)))

(defun sweep-position (look-x look-z side step)
  (let* ((forward (if (= step 0) 2.4 -1.6))
         (width (if (= step 0) 3.2 -3.7)))
    (values (- (* look-x forward) (* look-z side width))
            (+ (* look-z forward) (* look-x side width)))))

(defun investigate-sweep (urgent searching completed)
  (and (or urgent searching) (< completed (if searching 2 1))))
