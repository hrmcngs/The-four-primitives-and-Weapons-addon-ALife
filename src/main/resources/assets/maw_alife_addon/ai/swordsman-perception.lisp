(defun field-of-view (dx dz look-x look-z)
  (let* ((distance-squared (+ (* dx dx) (* dz dz)))
         (dot (+ (* dx look-x) (* dz look-z))))
    (or (< distance-squared 0.001)
        (and (> dot 0) (> (* dot dot) (* 0.25 distance-squared))))))

(defun vision-max-range ()
  24)

(defun vision-candidate (distance-squared dx dz look-x look-z)
  (let* ((range (vision-max-range)))
    (and (<= distance-squared (* range range))
         (or (<= distance-squared 6.25) (field-of-view dx dz look-x look-z)))))

(defun vision-distance (distance-squared brightness crouching invisible)
  (let* ((range (* (+ 8 (* 16 (/ brightness 15)))
                   (if crouching 0.6 1)
                   (if invisible 0.35 1))))
    (<= distance-squared (* range range))))

(defun perception-sample (ticks entity-id)
  (= (mod (+ ticks entity-id) 5) 0))

(defun memory-expired (ticks-without-sight)
  (>= ticks-without-sight 100))

(defun memory-length ()
  200)

(defun spotting-delay (roll)
  (+ 5 (floor (* roll 5))))

(defun noise-turn (distance-squared front)
  (and (< distance-squared 25) (not front)))

(defun investigation-start (searching urgent)
  (if (or searching urgent) 0 25))

(defun investigation-update (distance-squared failed-paths navigation-done searching sweeping)
  (values (or (< distance-squared 6.25) (and (>= failed-paths 2) navigation-done))
          (if searching 1.05 0.85)
          (cond (sweeping 35) (searching 140) (t 80))
          20))

(defun investigation-look (delay-roll direction-roll)
  (values (+ 15 (floor (* delay-roll 15))) (* direction-roll 360)))
